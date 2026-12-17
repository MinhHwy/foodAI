'use strict';
// Unit tests for the HITL meal review pure logic (js/core/meal-review.js).
// Run: node --test tests/meal-review.test.cjs
const test = require('node:test');
const assert = require('node:assert/strict');
const R = require('../js/core/meal-review.js');

// Fixture mirrors the GET /api/v1/foods/{id}/variants response shape (FoodVariantDtos.Catalog).
const banhMiCatalog = {
	foodId: 5, foodNameVi: 'Bánh mì', baseNutritionStatus: 'PENDING',
	foodPortions: [
		{ id: 1, portionKey: 'MEDIUM', grams: 145, weightBasis: 'ESTIMATED_SERVING', variantSpecific: false },
		{ id: 2, portionKey: 'SMALL', grams: 108.75, weightBasis: 'ESTIMATED_SERVING', variantSpecific: false },
		{ id: 3, portionKey: 'LARGE', grams: 181.25, weightBasis: 'ESTIMATED_SERVING', variantSpecific: false }
	],
	variants: [
		{ id: 51, variantKey: 'khong_nhan', nameVi: 'Bánh mì không nhân', aliases: ['bánh mì không'], other: false, nutritionStatus: 'AVAILABLE',
			portions: [{ id: 10, portionKey: 'SMALL', grams: 60 }, { id: 11, portionKey: 'MEDIUM', grams: 80 }, { id: 12, portionKey: 'LARGE', grams: 100 }] },
		{ id: 52, variantKey: 'thit', nameVi: 'Bánh mì thịt', aliases: [], other: false, nutritionStatus: 'AVAILABLE',
			portions: [{ id: 13, portionKey: 'MEDIUM', grams: 145 }, { id: 14, portionKey: 'LARGE', grams: 181.25 }] },
		{ id: 53, variantKey: 'xiu_mai', nameVi: 'Bánh mì xíu mại', aliases: [], other: false, nutritionStatus: 'PENDING', portions: [] },
		{ id: 59, variantKey: 'khac', nameVi: 'Bánh mì khác', aliases: ['khác'], other: true, nutritionStatus: 'PENDING', portions: [] }
	]
};

const session = {
	sessionId: 77, status: 'COMPLETED', imageUrl: 'https://res.cloudinary.com/x/y.jpg', modelVersion: 'foodai-yolov8-v1',
	items: [
		{ id: 900, predictedLabel: 'banh_mi', predictedFoodId: 5, predictedFoodName: 'Bánh mì', confidenceScore: 0.82, status: 'PREDICTED',
			bboxX: 0.5, bboxY: 0.5, bboxWidth: 0.4, bboxHeight: 0.3 },
		{ id: 901, predictedLabel: 'pho_bo', predictedFoodId: 18, predictedFoodName: 'Phở bò', confidenceScore: 0.41, status: 'PREDICTED' }
	]
};

test('session items become independent AI cards without an assumed variant', () => {
	const review = R.createReviewFromSession(session);
	assert.equal(review.cards.length, 2);
	assert.deepEqual(review.cards.map(c => c.foodId), [5, 18]);
	for (const c of review.cards) {
		assert.equal(c.variantId, null, 'variant must never be auto-assumed (Scenario B)');
		assert.equal(c.source, 'AI');
	}
	assert.deepEqual(review.cards[0].bbox, { x: 0.5, y: 0.5, w: 0.4, h: 0.3 });
	assert.equal(review.cards[1].bbox, null);
});

test('selecting a variant defaults to its MEDIUM portion and uses variant-specific portions', () => {
	const card = R.createReviewFromSession(session).cards[0];
	R.changeVariant(card, 51, banhMiCatalog);
	assert.equal(card.variantId, 51);
	assert.equal(card.portionKey, 'MEDIUM');
	assert.deepEqual(R.portionOptions(banhMiCatalog, 51).map(p => p.grams), [60, 80, 100]);
	assert.deepEqual(R.selectionFields(card, banhMiCatalog), { variantId: 51, portionKey: 'MEDIUM' });
});

test('switching variant keeps a supported portion size, falls back to MEDIUM otherwise', () => {
	const card = R.createReviewFromSession(session).cards[0];
	R.changeVariant(card, 51, banhMiCatalog);
	card.portionKey = 'LARGE';
	R.changeVariant(card, 52, banhMiCatalog);
	assert.equal(card.portionKey, 'LARGE');
	card.portionKey = 'SMALL';
	R.changeVariant(card, 52, banhMiCatalog); // variant 52 has no SMALL
	assert.equal(card.portionKey, 'MEDIUM');
});

test('variant without own portions falls back to food-level portions', () => {
	assert.deepEqual(R.portionOptions(banhMiCatalog, 53).map(p => p.portionKey), ['SMALL', 'MEDIUM', 'LARGE']);
});

test('changing the base food resets variant, portion and custom grams (Scenario C)', () => {
	const card = R.createReviewFromSession(session).cards[0];
	R.changeVariant(card, 52, banhMiCatalog);
	card.mode = 'grams'; card.customGrams = '200';
	R.changeFood(card, 18);
	assert.equal(card.foodId, 18);
	assert.equal(card.variantId, null);
	assert.equal(card.portionKey, null);
	assert.equal(card.customGrams, '');
	assert.equal(card.mode, 'portion');
});

test('custom grams are sent instead of a portion; quantity only when not 1', () => {
	const card = R.createReviewFromSession(session).cards[0];
	R.changeVariant(card, 52, banhMiCatalog);
	card.quantity = 2;
	assert.deepEqual(R.selectionFields(card, banhMiCatalog), { variantId: 52, portionKey: 'MEDIUM', quantity: 2 });
	card.mode = 'grams'; card.customGrams = '173.456';
	assert.deepEqual(R.selectionFields(card, banhMiCatalog), { variantId: 52, consumedGrams: 173.46 });
});

test('custom variant name is only sent with the "other" variant', () => {
	const card = R.createReviewFromSession(session).cards[0];
	R.changeVariant(card, 59, banhMiCatalog);
	card.customVariantName = '  Bánh mì bì  ';
	assert.equal(R.selectionFields(card, banhMiCatalog).customVariantName, 'Bánh mì bì');
	R.changeVariant(card, 52, banhMiCatalog);
	assert.equal(card.customVariantName, '');
	assert.equal(R.selectionFields(card, banhMiCatalog).customVariantName, undefined);
});

test('validation requires food, variant (when catalog has variants) and a valid quantity', () => {
	const card = R.createManualCard();
	assert.match(R.validateCard(card, null), /chọn món/i);
	card.foodId = 5;
	assert.match(R.validateCard(card, banhMiCatalog), /biến thể/);
	R.changeVariant(card, 51, banhMiCatalog);
	assert.equal(R.validateCard(card, banhMiCatalog), null);
	card.mode = 'grams'; card.customGrams = '';
	assert.match(R.validateCard(card, banhMiCatalog), /Vui lòng nhập khối lượng/);
	card.customGrams = '0';
	assert.match(R.validateCard(card, banhMiCatalog), /0,01 g/);
	card.customGrams = '-5';
	assert.match(R.validateCard(card, banhMiCatalog), /0,01 g/);
	card.customGrams = '0.001';
	assert.match(R.validateCard(card, banhMiCatalog), /0,01 g/);
	card.customGrams = '0.01';
	assert.equal(R.validateCard(card, banhMiCatalog), null);
	card.customGrams = '300';
	assert.equal(R.validateCard(card, banhMiCatalog), null);
	card.customGrams = '5000';
	assert.equal(R.validateCard(card, banhMiCatalog), null);
	card.customGrams = '5000.01';
	assert.match(R.validateCard(card, banhMiCatalog), /5\.000 g/);
	card.customGrams = '999999';
	assert.match(R.validateCard(card, banhMiCatalog), /5\.000 g/);
	card.customGrams = 'abc';
	assert.match(R.validateCard(card, banhMiCatalog), /không hợp lệ/);
	card.customGrams = '120';
	assert.equal(R.validateCard(card, banhMiCatalog), null);
	card.mode = 'portion'; card.portionKey = 'LARGE'; card.quantity = 51; // 100g * 51 = 5100g > 5000g
	assert.match(R.validateCard(card, banhMiCatalog), /5\.000 g|Số khẩu phần/);
	card.quantity = 1;
	card.removed = true;
	assert.equal(R.validateCard(card, banhMiCatalog), null, 'removed cards are not validated');
});

test('preview request contains only active cards with a food, keyed by card', () => {
	const review = R.createReviewFromSession(session);
	review.cards[1].removed = true; // incorrect detection removed (Scenario D)
	const manual = R.createManualCard();
	review.cards.push(manual); // manual card without food yet
	R.changeVariant(review.cards[0], 52, banhMiCatalog);
	const body = R.previewRequest(review, { 5: banhMiCatalog });
	assert.deepEqual(body, { items: [{ clientKey: 'ai-900', foodId: 5, variantId: 52, portionKey: 'MEDIUM' }] });
});

test('diary payload: AI cards reference recognition items, manual cards carry their selection', () => {
	const review = R.createReviewFromSession(session);
	review.cards[1].removed = true;
	const manual = R.createManualCard();
	manual.foodId = 5;
	R.changeVariant(manual, 51, banhMiCatalog);
	manual.mode = 'grams'; manual.customGrams = '90';
	review.cards.push(manual);
	assert.deepEqual(R.diaryItems(review, { 5: banhMiCatalog }), [
		{ recognitionItemId: 900 },
		{ foodId: 5, variantId: 51, consumedGrams: 90 }
	]);
});

test('applyPreview maps results by clientKey and stores the meal summary', () => {
	const review = R.createReviewFromSession(session);
	R.applyPreview(review, {
		items: [{ clientKey: 'ai-900', calculationStatus: 'CALCULATED', nutrition: { caloriesKcal: 322.05 } }],
		summary: { status: 'PARTIAL', itemCount: 2, missingItemCount: 1, knownSubtotal: { caloriesKcal: 322.05, proteinG: 18, carbsG: 43.21, fatG: 8.41 } }
	});
	assert.equal(review.cards[0].preview.nutrition.caloriesKcal, 322.05);
	assert.equal(review.cards[1].preview, null);
	assert.equal(review.summary.status, 'PARTIAL');
});

test('totals never present an incomplete meal as complete (Scenario E)', () => {
	const partial = R.totalsText({ status: 'PARTIAL', itemCount: 2, missingItemCount: 1, knownSubtotal: { caloriesKcal: 100, proteinG: 1, carbsG: 2, fatG: 3 } }, 2);
	assert.match(partial, /CHƯA ĐẦY ĐỦ \(1\/2/);
	const unknown = R.totalsText({ status: 'UNKNOWN', itemCount: 1, missingItemCount: 1, total: null, knownSubtotal: null }, 1);
	assert.match(unknown, /Chưa tính được/);
	assert.doesNotMatch(unknown, /0 kcal/);
	const complete = R.totalsText({ status: 'COMPLETE', total: { caloriesKcal: 250, proteinG: 10, carbsG: 30, fatG: 5 }, containsUnverifiedData: true }, 1);
	assert.match(complete, /^Tổng bữa ăn: 250 kcal/);
	assert.match(complete, /ước tính/);
	assert.match(R.totalsText(null, 0), /Chưa có món/);
});

test('unavailable text explains missing nutrition instead of showing zero', () => {
	assert.match(R.unavailableText({ calculationStatus: 'UNAVAILABLE', missingReasons: ['NUTRITION_PENDING'] }), /chưa có dữ liệu dinh dưỡng có nguồn/);
	assert.match(R.unavailableText({ calculationStatus: 'UNAVAILABLE', missingReasons: ['CUSTOM_VARIANT', 'NUTRITION_PENDING'] }), /tự nhập/);
	assert.equal(R.unavailableText({ calculationStatus: 'INVALID', error: 'Biến thể không thuộc món ăn đã chọn.' }), 'Biến thể không thuộc món ăn đã chọn.');
});

test('variant filter is accent-insensitive, matches aliases and always keeps "other"', () => {
	assert.deepEqual(R.filterVariants(banhMiCatalog, 'thit').map(v => v.id), [52, 59]);
	assert.deepEqual(R.filterVariants(banhMiCatalog, 'KHÔNG').map(v => v.id), [51, 59]);
	assert.equal(R.filterVariants(banhMiCatalog, '').length, 4);
});

test('crop style maps center-normalized bbox to background position', () => {
	const style = R.cropStyle('https://res.cloudinary.com/a.jpg', { x: 0.5, y: 0.5, w: 0.5, h: 0.5 });
	assert.match(style, /background-size:200\.00% 200\.00%/);
	assert.match(style, /background-position:50\.00% 50\.00%/);
	assert.equal(R.cropStyle(null, { x: 0.5, y: 0.5, w: 0.5, h: 0.5 }), null);
	assert.equal(R.cropStyle('u', { x: 0.5, y: 0.5, w: 0, h: 0.5 }), null);
});
