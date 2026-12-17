// Read-only network diagnosis: no key, backend, Places queries or replacement tiles.
const { chromium } = require('playwright');
const http = require('node:http'), fs = require('node:fs'), path = require('node:path');
const out = path.resolve(__dirname, '../../artifacts/tile-diagnostic', new Date().toISOString().replace(/[:.]/g, '-'));
fs.mkdirSync(out, { recursive: true });
const results = [];
const tile = 'https://tile.openstreetmap.org/0/0/0.png';
const server = http.createServer((req, res) => {
    res.setHeader('Content-Type', 'text/html; charset=utf-8');
    res.end('<!doctype html><title>FoodAI tile connectivity diagnostic</title><p>Real OSM tile, no mock.</p><img id="tile" alt="Real world tile" src="' + tile + '">');
});
(async () => {
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    try {
        for (const test of [{ name: 'installed-edge-normal-window', options: { channel: 'msedge', headless: false } },
            { name: 'playwright-chromium-default', options: { headless: true } },
            { name: 'playwright-public-dns-diagnostic', options: { headless: true, args: ['--host-resolver-rules=MAP tile.openstreetmap.org 151.101.193.91'] } }]) {
            let browser;
            const result = { name: test.name, tileUrl: tile, responses: [], failures: [], decoded: false };
            try {
                browser = await chromium.launch(test.options);
                const page = await browser.newPage();
                page.on('response', response => { if (response.url() === tile) result.responses.push({ status: response.status(), contentType: response.headers()['content-type'] }); });
                page.on('requestfailed', request => { if (request.url() === tile) result.failures.push(request.failure()?.errorText); });
                await page.goto('http://127.0.0.1:' + server.address().port, { waitUntil: 'domcontentloaded' });
                await page.waitForFunction(() => document.getElementById('tile').complete, null, { timeout: 10000 }).catch(() => {});
                result.decoded = await page.locator('#tile').evaluate(img => img.complete && img.naturalWidth > 0);
                await page.screenshot({ path: path.join(out, test.name + '.png') });
            } catch (error) { result.error = error.message.split('\n')[0]; }
            finally { if (browser) await browser.close(); }
            results.push(result); console.log(JSON.stringify(result));
        }
    } finally {
        await new Promise(resolve => server.close(resolve));
        fs.writeFileSync(path.join(out, 'results.json'), JSON.stringify({ mocked: false, systemSettingsChanged: false, tlsVerificationDisabled: false, results }, null, 2));
        console.log('ARTIFACTS ' + out);
    }
})().catch(error => { console.error(error.message); process.exitCode = 1; });
