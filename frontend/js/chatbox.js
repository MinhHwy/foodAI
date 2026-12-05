(function () {
    "use strict";

    const MAX_MSG = 500;
    const HISTORY_LIMIT = 6;
    let history = [];
    let chatOpen = false;
    let sending = false;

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
            <div class="chatbox-messages" id="chatbox-messages">
                <div class="chat-msg bot">Xin chào! 👋 Tôi là trợ lý ẩm thực của FoodAI. Hãy hỏi tôi về món ăn, dinh dưỡng hoặc gợi ý bữa ăn nhé!</div>
            </div>
            <div class="chatbox-input-area">
                <textarea class="chatbox-input" id="chatbox-input" placeholder="Hỏi về món ăn, dinh dưỡng..." rows="1" maxlength="${MAX_MSG}"></textarea>
                <button class="chatbox-send" id="chatbox-send">Gửi</button>
            </div>
        `;
        document.body.appendChild(container);

        const messagesEl = container.querySelector("#chatbox-messages");
        const inputEl = container.querySelector("#chatbox-input");
        const sendBtn = container.querySelector("#chatbox-send");
        const closeBtn = container.querySelector(".chatbox-close");

        toggle.addEventListener("click", () => {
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

    function sendMessage(inputEl, messagesEl, sendBtn) {
        if (sending) return;
        const text = inputEl.value.trim();
        if (!text) return;

        appendMsg(messagesEl, text, "user");
        inputEl.value = "";
        sending = true;
        sendBtn.disabled = true;

        const typingEl = showTyping(messagesEl);

        const token = getToken();
        const headers = { "Content-Type": "application/json" };
        if (token) headers["Authorization"] = "Bearer " + token;

        const body = JSON.stringify({
            message: text.substring(0, MAX_MSG),
            history: history.slice(-HISTORY_LIMIT)
        });

        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 12000);

        fetch((window.FoodAIConfig?.apiBaseUrl || "") + "/api/v1/chat/food-assistant", {
            method: "POST",
            headers,
            body,
            signal: controller.signal
        })
        .then(r => r.json())
        .then(data => {
            clearTimeout(timeout);
            removeTyping(typingEl);
            const reply = data.reply || "Xin lỗi, tôi không thể trả lời ngay bây giờ.";
            appendBotMsg(messagesEl, reply, data.suggestedDishes, data.estimatedCalories, inputEl, messagesEl, sendBtn);
            history.push({ role: "user", content: text });
            history.push({ role: "model", content: reply });
            if (history.length > 20) history = history.slice(-20);
        })
        .catch(() => {
            clearTimeout(timeout);
            removeTyping(typingEl);
            appendMsg(messagesEl, "Trợ lý FoodAI hiện đang bận, bạn vui lòng thử lại sau nhé!", "bot");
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
