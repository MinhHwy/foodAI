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

async function confirmRecognitionItem(sessionId, itemId, payload) {
    try { return await recognitionApi.reviewItem(sessionId, itemId, payload); }
    catch (error) {
        if (error.status === 401 || (error.status && error.status !== 409 && error.status < 500)) throw error;
        // A lost PATCH response may mean the confirmation has already committed.
        const session = await recognitionApi.getSession(sessionId);
        const item = session.items?.find(i => i.id === itemId);
        if (item?.status === 'CONFIRMED' && item.selectedFoodId === payload.foodId &&
            (payload.consumedGrams == null || Number(item.estimatedGrams) === Number(payload.consumedGrams))) return session;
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
        payload.items.every(i => i.consumedGrams == null ||
            Number(existing.items.find(s => s.recognitionItemId === i.recognitionItemId)?.consumedGrams) === Number(i.consumedGrams));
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
