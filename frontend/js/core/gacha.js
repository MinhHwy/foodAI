// DISCOVERY-GACHA-FOUNDATION-01: Food Gacha presentation state & race-safe controller.
// Eligibility, allergy filtering, and random selection run on Backend (/api/v1/discovery/gacha).
(function (root) {
    function createGachaController({ spinApi, onUpdate, isReducedMotion } = {}) {
        let status = 'IDLE'; // IDLE | SPINNING | RESULT | EMPTY | ERROR
        let currentDish = null;
        let allergyContext = null;
        let poolSize = 0;
        let remainingUnseenCount = 0;
        let error = '';
        let excludeDishKeys = [];
        let spinSeq = 0;
        let spinTimer = null;

        const notify = () => {
            if (typeof onUpdate === 'function') onUpdate(getSnapshot());
        };

        function getSnapshot() {
            return Object.freeze({
                status,
                currentDish,
                allergyContext,
                poolSize,
                remainingUnseenCount,
                error,
                excludeDishKeys: [...excludeDishKeys]
            });
        }

        function reset() {
            spinSeq += 1;
            if (spinTimer) clearTimeout(spinTimer);
            spinTimer = null;
            status = 'IDLE';
            currentDish = null;
            error = '';
            excludeDishKeys = [];
            notify();
        }

        async function spin(filters = {}) {
            if (status === 'SPINNING') return getSnapshot();
            if (typeof spinApi !== 'function') {
                status = 'ERROR';
                error = 'Chưa kết nối được dịch vụ Food Gacha.';
                notify();
                return getSnapshot();
            }

            const seq = ++spinSeq;
            status = 'SPINNING';
            error = '';
            notify();

            const reduced = typeof isReducedMotion === 'function'
                ? isReducedMotion()
                : Boolean(root?.matchMedia?.('(prefers-reduced-motion: reduce)')?.matches);
            const minSpinMs = reduced ? 160 : 900;
            const startedAt = Date.now();

            try {
                const payload = {
                    mealType: filters.mealType || 'ALL',
                    mode: filters.mode || 'ALL',
                    maxBudgetVnd: filters.maxBudgetVnd || null,
                    preferredTags: Array.isArray(filters.preferredTags) ? filters.preferredTags : [],
                    excludeDishKeys: [...excludeDishKeys]
                };
                const res = await spinApi(payload);
                const elapsed = Date.now() - startedAt;
                if (elapsed < minSpinMs) {
                    await new Promise(resolve => {
                        spinTimer = setTimeout(resolve, minSpinMs - elapsed);
                    });
                }
                if (seq !== spinSeq) return getSnapshot();

                allergyContext = res?.allergyContext || null;
                poolSize = Number.isFinite(res?.poolSize) ? res.poolSize : 0;
                remainingUnseenCount = Number.isFinite(res?.remainingUnseenCount) ? res.remainingUnseenCount : 0;

                if (res?.status === 'NO_ELIGIBLE_DISHES' || !res?.dish) {
                    status = 'EMPTY';
                    currentDish = null;
                } else {
                    status = 'RESULT';
                    currentDish = res.dish;
                    if (res.dish.dishKey && !excludeDishKeys.includes(res.dish.dishKey)) {
                        excludeDishKeys.push(res.dish.dishKey);
                    }
                    if (remainingUnseenCount === 0) {
                        excludeDishKeys = [];
                    }
                }
            } catch (err) {
                if (seq !== spinSeq) return getSnapshot();
                status = 'ERROR';
                error = err?.message || 'Không thể quay món lúc này. Vui lòng thử lại.';
            }
            notify();
            return getSnapshot();
        }

        return Object.freeze({ getSnapshot, spin, reset });
    }

    const api = Object.freeze({ createGachaController });
    if (typeof module !== 'undefined' && module.exports) {
        module.exports = api;
    }
    if (root) {
        root.FoodAIGacha = api;
    }
})(typeof window !== 'undefined' ? window : globalThis);
