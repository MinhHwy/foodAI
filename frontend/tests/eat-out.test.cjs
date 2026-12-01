const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const eatOut = require('../js/core/eat-out.js');
const catalogRaw = JSON.parse(fs.readFileSync(path.join(__dirname, '../data/eat-out-prices.v1.json'), 'utf8'));

test('EO01 Google Maps URL encodes Vietnamese diacritics without GPS or API key', () => {
    const urlStr = eatOut.buildGoogleMapsDishSearchUrl({ dishName: 'Phở bò' });
    const url = new URL(urlStr);
    assert.equal(url.origin, 'https://www.google.com');
    assert.equal(url.pathname, '/maps/search/');
    assert.equal(url.searchParams.get('api'), '1');
    assert.equal(url.searchParams.get('query'), 'quán Phở bò gần đây');
    assert.ok(urlStr.includes(encodeURIComponent('quán Phở bò gần đây')));
    assert.equal(url.searchParams.has('key'), false);
    assert.equal(url.searchParams.has('origin'), false);
});

test('EO02 Google Maps URL supports dynamic dish name, selected region and missing fallback', () => {
    const withRegion = new URL(eatOut.buildGoogleMapsDishSearchUrl({ dishName: 'Bánh mì', region: 'Hải Châu, Đà Nẵng' }));
    assert.equal(withRegion.searchParams.get('query'), 'quán Bánh mì Hải Châu, Đà Nẵng');

    const regionOnly = new URL(eatOut.buildGoogleMapsDishSearchUrl({ dishName: '', region: 'Đà Nẵng' }));
    assert.equal(regionOnly.searchParams.get('query'), 'quán ăn Đà Nẵng');

    const fallback = new URL(eatOut.buildGoogleMapsDishSearchUrl({}));
    assert.equal(fallback.searchParams.get('query'), 'quán ăn gần đây');
});

test('EO03 eat-out-prices.v1.json passes validation, preserves ESTIMATED status and lookups', () => {
    const valid = eatOut.validateEatOutPriceCatalog(catalogRaw);
    assert.equal(valid.items.length, 20);
    for (const item of valid.items) {
        assert.ok(item.minPriceVnd <= item.referencePriceVnd && item.referencePriceVnd <= item.maxPriceVnd);
        assert.equal(item.currency, 'VND');
        assert.equal(item.verificationStatus, 'ESTIMATED');
    }
    const pho = eatOut.getEatOutPrice(39, valid);
    assert.equal(pho.nameVi, 'Phở bò');
    assert.match(eatOut.formatEatOutPriceRange(pho), /35\.000–70\.000 VND \/ 1 tô/);

    assert.throws(() => eatOut.validateEatOutPriceCatalog({
        items: [{ foodId: 1, nameVi: 'Test', minPriceVnd: 50000, maxPriceVnd: 30000, referencePriceVnd: 40000, servingUnit: '1 phần', estimationBasis: 'x', updatedAt: '2026-11-30', verificationStatus: 'ESTIMATED' }]
    }));
});

test('EO04 Eat Out UI renders dish cards, estimated price disclaimer, Google Maps links and 0 Geoapify calls', () => {
    let geoapifyCalls = 0;
    const valid = eatOut.validateEatOutPriceCatalog(catalogRaw);
    const ctx = vm.createContext({
        window: {
            FoodAIEatOut: { ...eatOut, getCachedCatalog: () => valid, loadEatOutPrices: async () => valid },
            apiFetch: () => { geoapifyCalls++; throw new Error('Must not call Geoapify'); }
        },
        esc: v => String(v ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;'),
        document: { querySelectorAll: () => [] }
    });
    vm.runInContext(fs.readFileSync(path.join(__dirname, '../js/pages/eat-out.js'), 'utf8'), ctx);
    const html = vm.runInContext('window.FoodAIEatOutPage.renderPanel()', ctx);
    assert.match(html, /Phở bò/);
    assert.match(html, /ESTIMATED/);
    assert.match(html, /Giá thực tế tại quán có thể thay đổi/);
    assert.match(html, /target="_blank" rel="noopener noreferrer"/);
    assert.match(html, /https:\/\/www\.google\.com\/maps\/search\/\?api=1&amp;query=/);
    assert.equal(geoapifyCalls, 0);
});
