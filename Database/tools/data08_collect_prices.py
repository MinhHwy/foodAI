"""Bounded factual-price collection. No database, browser, credentials or assets.

Policy inspection is separate from collection. A robots allow is not a reuse license.
Reviewed source policy must be supplied explicitly; unresolved policy fails closed.
"""
import argparse
from datetime import datetime, timezone
from decimal import Decimal, InvalidOperation
import hashlib
from html.parser import HTMLParser
import json
import re
import time
import unicodedata
from urllib import request, parse, robotparser

AGENT = 'FoodAI-Data08-Research/1.0'
LIMIT = 2 * 1024 * 1024


class Blocked(ValueError):
    pass


class NoRedirect(request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def transport(url):
    opener = request.build_opener(NoRedirect())
    try:
        response = opener.open(request.Request(url, headers={
            'User-Agent': AGENT, 'Accept': 'text/html,text/plain;q=0.9',
            'Cache-Control': 'no-cache'}), timeout=15)
    except request.HTTPError as error:
        response = error
    with response:
        body = response.read(LIMIT + 1)
        return response.code, dict(response.headers.items()), body


def sha(data):
    return hashlib.sha256(data).hexdigest()


def fold(value):
    return ''.join(c for c in unicodedata.normalize('NFD', value.lower().replace('đ', 'd'))
                   if unicodedata.category(c) != 'Mn')


class Client:
    def __init__(self, origin, send=transport, clock=time.monotonic, sleep=time.sleep):
        part = parse.urlsplit(origin)
        if part.scheme != 'https' or part.username or part.password or part.port not in (None, 443):
            raise Blocked('HTTPS origin required')
        if not part.hostname or part.path not in ('', '/') or part.query or part.fragment:
            raise Blocked('Exact origin required')
        self.origin = origin.rstrip('/')
        self.send, self.clock, self.sleep = send, clock, sleep
        self.started, self.last, self.attempts = clock(), None, 0
        self.delay, self.robots = 3.0, None
        self.evidence = []
        self.stopped = False

    def checked_url(self, url):
        p = parse.urlsplit(url)
        if (p.scheme + '://' + p.netloc != self.origin or p.username or p.password
                or p.fragment or p.query or '\\' in url or '%' in p.path
                or any(x in p.path.split('/') for x in ('.', '..'))):
            raise Blocked('Off-origin/ambiguous URL rejected')
        return url

    def get(self, url, bootstrap=False):
        for hop in range(4):
            self.checked_url(url)
            if self.stopped:
                raise Blocked('Run already stopped')
            if not bootstrap and (self.robots is None or not self.robots.can_fetch(AGENT, url)):
                raise Blocked('Robots unresolved or disallowed')
            if self.attempts >= 60:
                raise Blocked('Request budget exhausted')
            wait = 0 if self.last is None else max(0, self.delay - (self.clock() - self.last))
            if self.clock() - self.started + wait >= 600:
                raise Blocked('Run deadline exhausted')
            if wait:
                self.sleep(wait)
            self.last = self.clock()
            self.attempts += 1  # No refund, including redirects and failures.
            try:
                code, headers, body = self.send(url)
            except Exception:
                self.stopped = True
                raise Blocked('Transport failed; no retry') from None
            headers = {k.lower(): v for k, v in headers.items()}
            self.evidence.append(dict(url=url, status=code, bodySha256=sha(body),
                collectedAt=datetime.now(timezone.utc).isoformat(),
                cache={k: headers[k] for k in ('date', 'age', 'last-modified', 'cache-control') if k in headers}))
            if self.clock() - self.started >= 600:
                self.stopped = True
                raise Blocked('Run deadline exhausted during response')
            if len(body) > LIMIT:
                self.stopped = True
                raise Blocked('Response too large')
            if code in (301, 302, 303, 307, 308) and not bootstrap and hop < 3:
                url = parse.urljoin(url, headers.get('location', ''))
                continue  # Every hop rechecks robots, origin, delay and budget.
            content_type = headers.get('content-type', '')
            if code != 200 or not any(x in content_type for x in ('text/html', 'text/plain')):
                self.stopped = True
                raise Blocked('HTTP/type blocked; no retry')
            text = body.decode('utf-8-sig', errors='strict')
            if re.search(r'captcha|cf-chl-|verify you are human', text, re.I):
                self.stopped = True
                raise Blocked('Challenge detected')
            return url, headers, text
        raise Blocked('Redirect limit')

    def inspect_policy(self, terms_url):
        _, _, text = self.get(self.origin + '/robots.txt', bootstrap=True)
        if '<html' in text.lower() or not re.search(r'^\s*user-agent\s*:', text, re.I | re.M):
            raise Blocked('Invalid robots response')
        self.robots = robotparser.RobotFileParser()
        self.robots.parse(text.splitlines())
        delay = self.robots.crawl_delay(AGENT)
        rate = self.robots.request_rate(AGENT)
        self.delay = max(3.0, delay or 0, rate.seconds / rate.requests if rate else 0)
        _, _, terms = self.get(terms_url)
        # Do not save terms body: it may contain payment details or unrelated content.
        return {'origin': self.origin, 'termsUrl': terms_url, 'robotsSha256': self.evidence[0]['bodySha256'],
                'termsSha256': sha(terms.encode('utf-8')), 'permissionStatus': 'UNRESOLVED',
                'note': 'Source-level review required; robots is not reuse permission',
                'restrictionSignals': [word for word in ('scrap', 'robot', 'crawl', 'sao chep', 'ban quyen')
                                       if word in fold(terms)], 'requests': list(self.evidence)}


class Listings(HTMLParser):
    """Category h3 title/link followed by h4 price. Never retain descriptions."""
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.tag, self.parts, self.href, self.pending, self.rows = None, [], '', None, []

    def handle_starttag(self, tag, attrs):
        if tag in ('h3', 'h4'):
            self.tag, self.parts = tag, []
            if tag == 'h3':
                self.href = ''
        if tag == 'a' and self.tag == 'h3':
            self.href = dict(attrs).get('href', '')

    def handle_data(self, data):
        if self.tag:
            self.parts.append(data)

    def handle_endtag(self, tag):
        if tag == self.tag:
            value = ' '.join(' '.join(self.parts).split())
            if tag == 'h3':
                self.pending = (value, self.href)
            elif self.pending:
                self.rows.append((*self.pending, value))
                self.pending = None
            self.tag = None


def normalize(name, price):
    # Explicit VND marker and strict grouping; do not turn contact/missing into zero.
    m = re.fullmatch(r'\s*([1-9]\d{0,2}(?:[.,]\d{3})*|[1-9]\d*)\s*(?:vnd|vnđ|đ|₫)\s*', price, re.I)
    mass = re.search(r'(?<![\w.,-])(\d+(?:[.,]\d+)?)\s*(kg|gram|gr|g)\b', name, re.I)
    if not m or not mass:
        return {'priceStatus': 'UNKNOWN', 'reason': 'MISSING_EXPLICIT_PRICE_OR_MASS'}
    try:
        amount = Decimal(m[1].replace('.', '').replace(',', ''))
        grams = Decimal(mass[1].replace(',', '.')) * (1000 if mass[2].lower() == 'kg' else 1)
    except InvalidOperation:
        return {'priceStatus': 'UNKNOWN', 'reason': 'INVALID_DECIMAL'}
    if grams <= 0:
        return {'priceStatus': 'UNKNOWN', 'reason': 'INVALID_MASS'}
    return dict(priceStatus='ESTIMATED', amountVnd=str(amount), basisQuantity=str(grams), unit='G',
                vndPerKg=format(amount * 1000 / grams, 'f'), costBasis='PURCHASE_MASS_ESTIMATE',
                edibleBasisVerified=False, runtimeEligibility='CATALOG_ONLY',
                reason='IDENTITY_SOURCE_AND_RUNTIME_REVIEW_REQUIRED')


def mapping_proposals(product, definitions):
    """Exact reviewed names/aliases only; no fuzzy approval or suffix stripping."""
    product = fold(product).strip()
    candidates = [d['ingredientKey'] for d in definitions
                  if product in {fold(x).strip() for x in d.get('reviewedProductNames', [])}]
    return {'ingredientKey': candidates[0] if len(candidates) == 1 else None,
            'mappingStatus': 'PROPOSED' if len(candidates) == 1 else 'UNKNOWN'}


def collect(client, policy, reviewed, categories, definitions):
    if len(definitions) > 77 or len({d['ingredientKey'] for d in definitions}) != len(definitions):
        raise Blocked('Definition inventory limit/duplicate')
    if (reviewed.get('permissionStatus') != 'SOURCE_REVIEWED'
            or not reviewed.get('reviewedBy') or not reviewed.get('usageBasis')
            or any(reviewed.get(k) != policy[k] for k in ('origin', 'termsUrl', 'robotsSha256', 'termsSha256'))
            or not reviewed.get('regionEvidenceUrl') or reviewed.get('region') != 'DN_PILOT'):
        raise Blocked('Source reuse/region policy unresolved; no category dispatch')
    if not 1 <= len(categories) <= 6 or len(set(categories)) != len(categories):
        raise Blocked('Category limit/duplicates')
    rows, seen = [], set()
    for url in categories:
        actual, headers, html = client.get(url)
        parser = Listings()
        parser.feed(html)
        age = headers.get('age', '0')
        fresh = age.isdigit() and int(age) == 0
        for name, href, price in parser.rows:
            identity = (name, href, price)
            if identity in seen:
                continue
            seen.add(identity)
            value = dict(name=name, originalPrice=price, sourceUrl=actual,
                         productUrl=parse.urljoin(client.origin + '/', href), region='DN_PILOT',
                         collectedAt=client.evidence[-1]['collectedAt'], freshnessDays=7,
                         observationEvidenceSha256=client.evidence[-1]['bodySha256'],
                         freshnessStatus='NEW_HTTP_OBSERVATION' if fresh else 'UNKNOWN_CACHED_RESPONSE',
                         **normalize(name, price), **mapping_proposals(name, definitions))
            if not fresh:
                value.update(priceStatus='UNKNOWN', reason='CACHE_AGE_NOT_FRESH')
            rows.append(value)
    return rows


def main():
    from pathlib import Path
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--origin', required=True)
    parser.add_argument('--terms-url', required=True)
    parser.add_argument('--out', type=Path, required=True)
    parser.add_argument('--reviewed-policy', type=Path)
    parser.add_argument('--category', action='append', default=[])
    parser.add_argument('--definitions', type=Path)
    args = parser.parse_args()
    args.out.mkdir(exist_ok=False, parents=True)
    client = Client(args.origin)
    result = dict(task='DATA-08', approved=False, status='BLOCKED', products=[], databaseAccess=False)
    exit_code = 2
    try:
        policy = client.inspect_policy(args.terms_url)
        result['policy'] = policy
        if args.reviewed_policy:
            reviewed = json.loads(args.reviewed_policy.read_text(encoding='utf-8'))
            definitions = json.loads(args.definitions.read_text(encoding='utf-8')) if args.definitions else []
            result['products'] = collect(client, policy, reviewed, args.category, definitions)
            result['status'] = 'PENDING_OWNER_MAPPING_REVIEW'
            exit_code = 0
        else:
            result['reason'] = 'SOURCE_POLICY_REVIEW_REQUIRED'
    except (Blocked, UnicodeError, OSError, ValueError) as error:
        result['reason'] = type(error).__name__ + ': ' + str(error)
    finally:
        result['requests'] = client.evidence
        (args.out / 'collection.json').write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps({'status': result['status'], 'products': len(result['products']),
                      'attempts': client.attempts, 'databaseAccess': False}))
    return exit_code


if __name__ == '__main__':
    raise SystemExit(main())
