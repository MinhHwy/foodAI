const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');
const path = require('node:path');
function browser() {
    const context = vm.createContext({ state: { search: '', diaryMeals: [], diaryDate: '2026-11-08' },
        window: { FoodAIConfig: { apiBaseUrl: 'http://test.invalid' } }, setTimeout, clearTimeout,
        esc: String, pageHeading: () => '', button: () => '', mealNames: ['Breakfast'],
        localDateInputValue: () => '2026-11-08', foods: [] });
    for (const file of ['core/api.js', 'core/catalog.js', 'pages/diary.js', 'shared/dialogs.js', 'pages/dashboard.js']) {
        vm.runInContext(fs.readFileSync(path.join(__dirname, '../js', file), 'utf8'), context);
    }
    return context;
}
test('null and blank numbers are unknown; genuine zero is retained', () => {
    const c = browser();
    assert.equal(vm.runInContext('nullableNumber(null)', c), null);
    assert.equal(vm.runInContext('nullableNumber("")', c), null);
    assert.equal(vm.runInContext('nullableNumber(0)', c), 0);
    assert.equal(vm.runInContext('fmtNumber(null)', c), '—');
    assert.notEqual(vm.runInContext('nutritionText(null, " kcal")', c), '0 kcal');
});
test('all four aggregate states preserve coverage and never label a subtotal as total', () => {
    const c = browser();
    assert.equal(vm.runInContext('summarizeNutrition([]).status', c), 'EMPTY');
    assert.equal(vm.runInContext('summarizeNutrition([{nutrition:null}]).knownSubtotal', c), null);
    c.known = { nutrition: { caloriesKcal: 10, proteinG: 1, carbsG: 2, fatG: 3 } };
    const partial = vm.runInContext('summarizeNutrition([known,{nutrition:null}])', c);
    assert.equal(partial.status, 'PARTIAL'); assert.equal(partial.total, null);
    assert.equal(partial.knownSubtotal.caloriesKcal, 10); assert.equal(partial.missingItemCount, 1);
    assert.equal(vm.runInContext('summarizeNutrition([known]).status', c), 'COMPLETE');
});
test('nullable fields inside a truthy nutrition object are not counted as calculated', () => {
    const c = browser();
    assert.equal(vm.runInContext('summarizeNutrition([{nutrition:{caloriesKcal:null,proteinG:null,carbsG:null,fatG:null}}]).status', c), 'UNKNOWN');
});
test('diary renders unknown nutrition without zero calories', () => {
    const c = browser();
    c.state.diarySummary = { status: 'UNKNOWN', total: null, knownSubtotal: null, missingItemCount: 1 };
    c.state.diaryMeals = [{ mealType: 'BREAKFAST', nutritionSummary: c.state.diarySummary,
        items: [{ foodName: 'Pending dish', consumedGrams: null, nutrition: null }] }];
    const html = vm.runInContext('diaryView()', c);
    assert.ok(html.includes('Pending dish')); assert.ok(!html.includes('0 kcal'));
});
test('dashboard and diary agree on fractional grams without nutrition totals', () => {
    const c = browser();
    c.state.dashboardSummary = c.state.diarySummary = { status: 'UNKNOWN', total: null, missingItemCount: 2 };
    c.state.dashboardMeals = c.state.diaryMeals = [{ mealType: 'BREAKFAST', nutritionSummary: c.state.diarySummary,
        items: [{ foodName: 'A', consumedGrams: 0.01 }, { foodName: 'B', consumedGrams: 137.25 }] }];
    for (const view of ['diaryView()', 'dashboardView()']) {
        const html = vm.runInContext(view, c);
        assert.ok(html.includes('0,01 g') && html.includes('137,25 g'), view);
    }
});
test('save dialog identifies each detection, including repeated food names', () => {
    const c = browser(); c.state.recognitionSession = { items: [
        { id: 17, predictedLabel: 'pho_bo', status: 'PREDICTED' },
        { id: 18, predictedLabel: 'pho_bo', status: 'PREDICTED', nutrition: { caloriesKcal: 168.82 } }] };
    const html = vm.runInContext('saveDialog()', c);
    assert.ok(html.includes('data-log-item="17"')); assert.ok(html.includes('data-log-item="18"'));
    assert.ok(html.includes('data-item-grams="17"')); assert.ok(!html.includes('420 kcal'));
    assert.ok(html.includes('data-save-kcal="17">Chưa có dữ liệu calo'));
    assert.ok(html.includes('data-save-kcal="18">168,82 kcal'));
});
test('catalog requests server pagination and does not fall back to demo foods', async () => {
    const c = browser(); c.foods = []; c.render = () => {};
    let requested;
    c.apiFetch = async url => { requested = url; return { data: { items: [{ id: 7, nameVi: 'Pending', nutritionStatus: 'PENDING' }], page: 1, totalPages: 2 } }; };
    await vm.runInContext('loadCatalog("pho bo", 1)', c);
    assert.ok(requested.includes('q=pho%20bo&page=1'));
    assert.equal(c.state.catalogItems[0].id, 7);
    c.apiFetch = async () => { throw new Error('offline'); };
    await vm.runInContext('loadCatalog()', c);
    assert.equal(c.state.catalogItems.length, 0); assert.equal(c.state.catalogError, 'offline');
});
test('dashboard shows partial recorded subtotal instead of a fabricated daily calorie budget', () => {
    const c = browser();
    c.state.dashboardSummary = { status: 'PARTIAL', total: null, knownSubtotal: { caloriesKcal: 120 }, missingItemCount: 1 };
    const html = vm.runInContext('dashboardView()', c);
    assert.ok(html.includes('120 kcal')); assert.ok(html.includes('1 món'));
    assert.ok(!html.includes('550')); assert.ok(!html.includes('98.4'));
});
test('preview subtotal uses rounded minor units and carries quality warnings', () => {
    const c = browser();
    const value = vm.runInContext('summarizeNutrition([0.1,0.2].map(n => ({nutrition:{caloriesKcal:n,proteinG:0,carbsG:0,fatG:0,unverified:true}})))', c);
    assert.equal(value.total.caloriesKcal, 0.3); assert.equal(value.containsUnverifiedData, true);
});
