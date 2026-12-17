'use strict';
// Phase 29 regression tests for diary pure helpers (js/pages/diary.js):
// BUG-001/005 (weight validation in Vietnamese), BUG-006 (thumbnails), BUG-008 (delete warning).
// Run: node --test tests/diary-phase29.test.cjs
const test = require('node:test');
const assert = require('node:assert/strict');
const D = require('../js/pages/diary.js');

test('BUG-001 & BUG-005: validateDiaryGrams enforces 0.01..5000 g with Vietnamese messages', () => {
	assert.match(D.validateDiaryGrams('').error, /Vui lòng nhập khối lượng/);
	assert.match(D.validateDiaryGrams('   ').error, /Vui lòng nhập khối lượng/);
	assert.match(D.validateDiaryGrams('abc').error, /không hợp lệ/);
	assert.match(D.validateDiaryGrams('Infinity').error, /không hợp lệ/);
	assert.match(D.validateDiaryGrams('0').error, /0,01 g/);
	assert.match(D.validateDiaryGrams('-10').error, /0,01 g/);
	assert.match(D.validateDiaryGrams('0.001').error, /0,01 g/);
	assert.deepEqual(D.validateDiaryGrams('0.01'), { valid: true, value: 0.01, error: null });
	assert.deepEqual(D.validateDiaryGrams('300'), { valid: true, value: 300, error: null });
	assert.deepEqual(D.validateDiaryGrams('5000'), { valid: true, value: 5000, error: null });
	assert.match(D.validateDiaryGrams('5000.01').error, /5\.000 g/);
	assert.match(D.validateDiaryGrams('999999').error, /5\.000 g/);
});

test('BUG-008: deleting one item from a multi-item meal keeps the meal', () => {
	const res = D.diaryDeleteWarning({
		foodName: 'Cá rô phi chiên',
		mealItemCount: 2,
		sectionItemCount: 2,
		mealSectionName: 'Bữa trưa'
	});
	assert.equal(res.isLastInMeal, false);
	assert.equal(res.isLastInSection, false);
	assert.match(res.html, /Cá rô phi chiên/);
	assert.match(res.html, /các món còn lại trong bữa vẫn được giữ nguyên/i);
	assert.doesNotMatch(res.html, /món cuối cùng/i);
});

test('BUG-008: deleting a single-item meal when other meals remain in the same section does not claim last item in section', () => {
	const res = D.diaryDeleteWarning({
		foodName: 'Bánh mì bơ (tự nhập)',
		mealItemCount: 1,
		sectionItemCount: 2,
		mealSectionName: 'Bữa trưa'
	});
	assert.equal(res.isLastInMeal, true);
	assert.equal(res.isLastInSection, false);
	assert.match(res.html, /Bánh mì bơ \(tự nhập\)/);
	assert.match(res.html, /Các món khác trong mục <strong>Bữa trưa<\/strong> vẫn được giữ nguyên/);
	assert.doesNotMatch(res.html, /món cuối cùng/i);
});

test('BUG-008: deleting the truly last item in the displayed meal section warns clearly', () => {
	const res = D.diaryDeleteWarning({
		foodName: 'Bánh mì trứng',
		mealItemCount: 1,
		sectionItemCount: 1,
		mealSectionName: 'Bữa trưa'
	});
	assert.equal(res.isLastInMeal, true);
	assert.equal(res.isLastInSection, true);
	assert.match(res.html, /món cuối cùng trong mục <strong>Bữa trưa<\/strong>/);
});

test('BUG-006: renderDiaryThumbnail uses recognition crop, neutral placeholder for custom, and base food fallback for manual', () => {
	globalThis.window = { FoodAIMealReview: require('../js/core/meal-review.js') };
	globalThis.foodImageSrc = (f) => `images/foods/${f.foodId || 'default'}.jpg`;
	globalThis.esc = (s) => String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

	const cropHtml = D.renderDiaryThumbnail({
		foodId: 5, foodName: 'Bánh mì trứng',
		imageUrl: 'https://res.cloudinary.com/demo/scan.jpg',
		bboxX: 0.5, bboxY: 0.5, bboxWidth: 0.4, bboxHeight: 0.4
	});
	assert.match(cropHtml, /diary-food-crop/);
	assert.match(cropHtml, /background-image:url/);

	const fullImgHtml = D.renderDiaryThumbnail({
		foodId: 5, foodName: 'Bánh mì trứng',
		imageUrl: 'https://res.cloudinary.com/demo/scan.jpg'
	});
	assert.match(fullImgHtml, /src="https:\/\/res\.cloudinary\.com\/demo\/scan\.jpg"/);
	assert.match(fullImgHtml, /class="diary-food-thumb"/);

	const customHtml = D.renderDiaryThumbnail({
		foodId: 5, foodName: 'Bánh mì bơ (tự nhập)', customVariantName: 'Bánh mì bơ'
	});
	assert.match(customHtml, /images\/food-placeholder\.svg/);

	const manualHtml = D.renderDiaryThumbnail({
		foodId: 19, baseFoodName: 'Thịt kho trứng', foodName: 'Thịt kho trứng gà'
	});
	assert.match(manualHtml, /images\/foods\/19\.jpg/);
});
