// MVP orchestration. No automatic diary writes until the user presses Save.
let recognitionPollController = null;
function stopRecognitionPolling() {
    recognitionPollController?.abort();
    recognitionPollController = null;
}

function recognitionPause(ms, signal) {
    return new Promise((resolve, reject) => {
        const abort = () => { clearTimeout(timer); reject(new DOMException('Cancelled', 'AbortError')); };
        const timer = setTimeout(() => { signal?.removeEventListener('abort', abort); resolve(); }, ms);
        if (signal?.aborted) abort(); else signal?.addEventListener('abort', abort, { once: true });
    });
}

async function waitForRecognition(id, options = {}) {
    const now = options.now || Date.now;
    const pause = options.pause || recognitionPause;
    const request = options.request || ((id, opts) => recognitionApi.getSession(id, opts));
    const signal = options.signal;
    const deadline = now() + (options.timeoutMs ?? 90000);
    for (let attempt = 0; attempt < (options.maxAttempts ?? 45) && now() < deadline; attempt++) {
        if (signal?.aborted) throw new DOMException('Cancelled', 'AbortError');
        const session = await request(id, { signal, timeoutMs: Math.min(15000, deadline - now()) });
        if (session?.sessionId !== id || !Array.isArray(session.items)) throw new Error('Phản hồi nhận diện không hợp lệ.');
        if (['COMPLETED', 'FAILED', 'REJECTED'].includes(session.status)) return session;
        await pause(Math.min(1000, Math.max(0, deadline - now())), signal);
    }
    throw new Error('Chờ nhận diện quá lâu. Hãy bấm Kiểm tra kết quả để thử lại.');
}

async function beginRecognitionPolling(id) {
    stopRecognitionPolling();
    const controller = new AbortController();
    recognitionPollController = controller;
    state.recognitionError = null;
    try {
        const session = await waitForRecognition(id, { signal: controller.signal });
        if (controller.signal.aborted || !state.authenticated || state.recognitionSession?.sessionId !== id) return;
        state.recognitionSession = session;
        if (session.status === 'COMPLETED') {
            await loadRecognitionNutrition(session);
            if (!controller.signal.aborted && state.authenticated)
                navigate(session.items.length > 1 ? 'recognition-multi' : 'recognition-single');
        } else render();
    } catch (error) {
        if (controller.signal.aborted || error.name === 'AbortError' || error.status === 401) return;
        state.recognitionError = error.message;
        render();
    } finally {
        if (recognitionPollController === controller) recognitionPollController = null;
    }
}

// Validate and snapshot every selected row before sending the first review.
function prepareRecognitionMeal(items) {
    return items.filter(i => i.status !== "REJECTED" && i.includeInDiary !== false).map(item => {
        if (!item.id) throw new Error("Thiếu mã món nhận diện; không thể xác nhận món này.");
        const foodId = item.selectedFoodId || item.predictedFoodId;
        if (!foodId) throw new Error(`Chưa ánh xạ món "${item.predictedLabel || "không xác định"}" sang món ăn trong danh mục.`);
        const raw = Object.hasOwn(item, "userGrams") ? item.userGrams : item.estimatedGrams;
        const grams = nullableNumber(raw);
        const name = item.selectedFoodName || item.predictedFoodName || item.predictedLabel || "Món ăn";
        if (item.gramsBadInput || (raw != null && raw !== "" &&
            (grams == null || grams < 0.01 || grams > 9999999.99 || Number(grams.toFixed(2)) !== grams))) {
            throw new Error(`${name} cần số gam từ 0,01 đến 9.999.999,99 với tối đa 2 chữ số thập phân. Có thể để trống.`);
        }
        // Omitting consumedGrams would reuse an existing estimate on the server.
        if (grams == null && item.estimatedGrams != null) {
            throw new Error(`${name} đang có khối lượng ${item.estimatedGrams} g. Hãy nhập khối lượng hoặc bỏ chọn món này.`);
        }
        return { item, foodId, grams };
    });
}

async function confirmRecognitionItem(sessionId, itemId, payload) {
    try { return await recognitionApi.reviewItem(sessionId, itemId, payload); }
    catch (error) {
        if (error.status === 401 || (error.status && error.status !== 409 && error.status < 500)) throw error;
        // A lost PATCH response may mean the confirmation has already committed.
        const session = await recognitionApi.getSession(sessionId);
        const item = session.items?.find(i => i.id === itemId);
        if (item?.status === 'CONFIRMED' && item.selectedFoodId === payload.foodId &&
            nullableNumber(item.estimatedGrams) === nullableNumber(payload.consumedGrams)) return session;
        throw error;
    }
}

async function findSavedRecognitionMeal(payload) {
    const date = new Date(payload.eatenAt);
    const from = new Date(date.getTime() - 86400000).toISOString().slice(0, 10);
    const to = new Date(date.getTime() + 86400000).toISOString().slice(0, 10);
    const history = await diaryApi.getHistory(from, to);
    if (!Array.isArray(history?.meals)) throw new Error('Không xác minh được nhật ký đã lưu.');
    const ids = payload.items.map(i => i.recognitionItemId);
    const existing = history.meals.find(m => m.items?.some(i => ids.includes(i.recognitionItemId)));
    if (!existing) return null;
    const storedIds = existing.items.map(i => i.recognitionItemId);
    const stamp = /Z$|[+-]\d\d:\d\d$/.test(existing.eatenAtUtc) ? existing.eatenAtUtc : existing.eatenAtUtc + 'Z';
    const same = storedIds.length === ids.length && ids.every(id => storedIds.includes(id)) &&
        existing.mealType === payload.mealType && new Date(stamp).getTime() === date.getTime() &&
        payload.items.every(i => nullableNumber(i.consumedGrams) === nullableNumber(
            existing.items.find(s => s.recognitionItemId === i.recognitionItemId)?.consumedGrams));
    if (!same) throw new Error('Món này đã được lưu với thông tin khác. Hãy kiểm tra nhật ký trước khi sửa.');
    return existing;
}

async function saveRecognitionMeal(payload) {
    if (payload.items.some(i => !i.recognitionItemId)) throw new Error('Thiếu mã nhận diện để xác minh lưu món.');
    const existing = await findSavedRecognitionMeal(payload);
    if (existing) return existing;
    try { return await diaryApi.saveMeal(payload); }
    catch (error) {
        if (error.status === 401 || (error.status && error.status !== 409 && error.status < 500)) throw error;
        const saved = await findSavedRecognitionMeal(payload);
        if (saved) return saved;
        throw error; // Unknown outcome is never displayed as success, and never blindly re-POSTed.
    }
}
