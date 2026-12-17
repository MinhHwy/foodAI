(function () {
    "use strict";

    const MAX_MSG = 500;
    const HISTORY_LIMIT = 6;
    const QUICK_PROMPTS = [
        "Hôm nay tôi đã ăn bao nhiêu calo?",
        "Mục tiêu calo hiện tại của tôi là gì?",
        "VERIFIED, ESTIMATED và PENDING nghĩa là gì?"
    ];
    let history = [];
    let chatOpen = false;
    let sending = false;
    let activeUserScope = null;
    let refs = null;

    function resolveChatUserScope() {
        const uid = typeof state !== "undefined" ? (state?.user?.id ?? state?.user?.userId ?? state?.user?.email) : null;
        if (uid != null && String(uid).trim() !== "") return String(uid).trim();
        const tok = typeof getToken === "function" ? getToken() : null;
        return tok ? "tok:" + String(tok).slice(0, 12) : "anon";
    }

    function renderWelcome(messagesEl, inputEl, sendBtn) {
        messagesEl.innerHTML = "";
        const welcome = document.createElement("div");
        welcome.className = "chat-msg bot";
        const p = document.createElement("div");
        p.textContent = "Xin chào! Tôi là trợ lý dinh dưỡng FoodAI. Bạn có thể hỏi về nhật ký ăn uống, mục tiêu calo hoặc dữ liệu dinh dưỡng của mình.";
        welcome.appendChild(p);
        const chips = document.createElement("div");
        chips.className = "chat-suggestions";
        QUICK_PROMPTS.forEach((q) => {
            const chip = document.createElement("button");
            chip.type = "button";
            chip.className = "chat-suggestion-chip";
            chip.textContent = q;
            chip.addEventListener("click", () => {
                inputEl.value = q;
                sendMessage(inputEl, messagesEl, sendBtn);
            });
            chips.appendChild(chip);
        });
        welcome.appendChild(chips);
        messagesEl.appendChild(welcome);
    }

    function resetChatSession(closePanel = true) {
        history = [];
        sending = false;
        activeUserScope = resolveChatUserScope();
        if (refs) {
            refs.sendBtn.disabled = false;
            refs.inputEl.value = "";
            renderWelcome(refs.messagesEl, refs.inputEl, refs.sendBtn);
            if (closePanel) {
                chatOpen = false;
                refs.container.classList.remove("open");
            }
        }
    }

    window.FoodAIChatbox = { reset: () => resetChatSession(true) };

    function init() {
        const toggle = document.createElement("button");
        toggle.className = "chatbox-toggle";
        toggle.setAttribute("aria-label", "Mở trợ lý FoodAI");
        toggle.innerHTML = '<img src="images/chat-icon.png" alt="FoodAI Chat">';
        document.body.appendChild(toggle);

        const container = document.createElement("div");
        container.className = "chatbox-container";
        container.innerHTML = `
            <div class="chatbox-header">
                <img src="images/chat-icon.png" alt="">
                <div class="chatbox-header-text">
                    <div class="chatbox-header-title">Trợ lý FoodAI</div>
                    <div class="chatbox-header-sub">Tư vấn ẩm thực & dinh dưỡng</div>
                </div>
                <button class="chatbox-close" aria-label="Đóng">&times;</button>
            </div>
            <div class="chatbox-messages" id="chatbox-messages"></div>
            <div class="chatbox-input-area">
                <textarea class="chatbox-input" id="chatbox-input" placeholder="Hỏi về nhật ký, mục tiêu calo, dinh dưỡng..." rows="1" maxlength="${MAX_MSG}"></textarea>
                <button class="chatbox-send" id="chatbox-send">Gửi</button>
            </div>
        `;
        document.body.appendChild(container);

        const messagesEl = container.querySelector("#chatbox-messages");
        const inputEl = container.querySelector("#chatbox-input");
        const sendBtn = container.querySelector("#chatbox-send");
        const closeBtn = container.querySelector(".chatbox-close");
        refs = { container, messagesEl, inputEl, sendBtn };
        activeUserScope = resolveChatUserScope();
        renderWelcome(messagesEl, inputEl, sendBtn);

        toggle.addEventListener("click", () => {
            const nextScope = resolveChatUserScope();
            if (nextScope !== activeUserScope) resetChatSession(false);
            chatOpen = !chatOpen;
            container.classList.toggle("open", chatOpen);
            if (chatOpen) inputEl.focus();
        });

        closeBtn.addEventListener("click", () => {
            chatOpen = false;
            container.classList.remove("open");
        });

        sendBtn.addEventListener("click", () => sendMessage(inputEl, messagesEl, sendBtn));
        inputEl.addEventListener("keydown", (e) => {
            if (e.key === "Enter" && !e.shiftKey) {
                e.preventDefault();
                sendMessage(inputEl, messagesEl, sendBtn);
            }
        });
    }

    function resolveActiveContextDate() {
        if (typeof state === "undefined" || !state) return null;
        const v = String(state.view || "");
        if (v === "diary" || v === "trends" || v === "diary-empty") {
            return typeof state.diaryDate === "string" && /^\d{4}-\d{2}-\d{2}$/.test(state.diaryDate)
                ? state.diaryDate
                : null;
        }
        if (v === "recommendations" || v === "recommend-detail" || v === "eat-out" || v === "cook-home") {
            if (typeof effectiveRecommendationDate === "function") {
                const eff = effectiveRecommendationDate();
                return typeof eff === "string" && /^\d{4}-\d{2}-\d{2}$/.test(eff) ? eff : null;
            }
        }
        return null;
    }

    function sendMessage(inputEl, messagesEl, sendBtn) {
        if (sending) return;
        const text = inputEl.value.trim();
        if (!text) return;

        const reqScope = resolveChatUserScope();
        if (reqScope !== activeUserScope) {
            resetChatSession(false);
        }

        appendMsg(messagesEl, text, "user");
        inputEl.value = "";
        sending = true;
        sendBtn.disabled = true;

        const typingEl = showTyping(messagesEl);

        const token = getToken();
        const headers = { "Content-Type": "application/json" };
        if (token) headers["Authorization"] = "Bearer " + token;

        const contextDate = resolveActiveContextDate();
        const payloadObj = {
            message: text.substring(0, MAX_MSG),
            history: history.slice(-HISTORY_LIMIT)
        };
        if (contextDate) payloadObj.contextDate = contextDate;
        const body = JSON.stringify(payloadObj);

        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 12000);

        fetch((window.FoodAIConfig?.apiBaseUrl || "") + "/api/v1/chat/food-assistant", {
            method: "POST",
            headers,
            body,
            signal: controller.signal
        })
        .then(async (r) => {
            if (!r.ok) {
                const errMsg = r.status === 401
                    ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại để hỏi về dữ liệu cá nhân."
                    : "Trợ lý FoodAI tạm thời không phản hồi (mã lỗi " + r.status + "). Vui lòng thử lại sau.";
                throw new Error(errMsg);
            }
            return r.json();
        })
        .then(data => {
            clearTimeout(timeout);
            removeTyping(typingEl);
            if (resolveChatUserScope() !== reqScope) return;
            const reply = data.reply || "Xin lỗi, tôi không thể trả lời ngay bây giờ.";
            appendBotMsg(messagesEl, reply, data.suggestedDishes, data.estimatedCalories, inputEl, messagesEl, sendBtn);
            history.push({ role: "user", content: text });
            history.push({ role: "model", content: reply });
            if (history.length > 20) history = history.slice(-20);
        })
        .catch((err) => {
            clearTimeout(timeout);
            removeTyping(typingEl);
            if (resolveChatUserScope() !== reqScope) return;
            const msg = err?.name === "AbortError"
                ? "Yêu cầu quá thời gian chờ. Bạn vui lòng gửi lại câu hỏi."
                : (err?.message || "Trợ lý FoodAI hiện đang bận, bạn vui lòng thử lại sau.");
            appendMsg(messagesEl, msg, "bot");
        })
        .finally(() => {
            sending = false;
            sendBtn.disabled = false;
        });
    }

    function appendMsg(container, text, role) {
        const div = document.createElement("div");
        div.className = "chat-msg " + role;
        div.textContent = text;
        container.appendChild(div);
        container.scrollTop = container.scrollHeight;
    }

    function appendBotMsg(container, text, dishes, calories, inputEl, messagesEl, sendBtn) {
        const div = document.createElement("div");
        div.className = "chat-msg bot";

        const replyP = document.createElement("div");
        replyP.textContent = text;
        div.appendChild(replyP);

        if (calories != null) {
            const calDiv = document.createElement("div");
            calDiv.className = "chat-calories";
            calDiv.textContent = "~" + calories + " kcal / phần";
            div.appendChild(calDiv);
        }

        if (dishes && dishes.length > 0) {
            const chipsDiv = document.createElement("div");
            chipsDiv.className = "chat-suggestions";
            dishes.forEach(dish => {
                const chip = document.createElement("span");
                chip.className = "chat-suggestion-chip";
                chip.textContent = dish;
                chip.addEventListener("click", () => {
                    inputEl.value = "Cho tôi biết thêm về món " + dish;
                    sendMessage(inputEl, messagesEl, sendBtn);
                });
                chipsDiv.appendChild(chip);
            });
            div.appendChild(chipsDiv);
        }

        container.appendChild(div);
        container.scrollTop = container.scrollHeight;
    }

    function showTyping(container) {
        const div = document.createElement("div");
        div.className = "chat-typing";
        div.innerHTML = "<span>●</span><span>●</span><span>●</span>";
        container.appendChild(div);
        container.scrollTop = container.scrollHeight;
        return div;
    }

    function removeTyping(el) {
        if (el && el.parentNode) el.parentNode.removeChild(el);
    }

    function getToken() {
        try { return localStorage.getItem("foodai-token"); } catch (e) { return null; }
    }

    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", init);
    } else {
        init();
    }
})();
