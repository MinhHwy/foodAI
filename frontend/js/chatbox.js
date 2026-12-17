(function () {
    "use strict";

    const MAX_MSG = 500;
    const HISTORY_LIMIT = 6;
    let history = [];
    let chatOpen = false;
    let sending = false;
    let consentStatus = null; // null = unknown, true = consented, false = not consented

    function isLoggedIn() {
        try { return !!localStorage.getItem("foodai-token"); } catch (e) { return false; }
    }

    function apiBase() {
        return window.FoodAIConfig?.apiBaseUrl || "";
    }

    function authHeaders() {
        const h = { "Content-Type": "application/json" };
        const token = getToken();
        if (token) h["Authorization"] = "Bearer " + token;
        return h;
    }

    function fetchConsent() {
        const token = getToken();
        if (!token) { consentStatus = false; return Promise.resolve(false); }
        return fetch(apiBase() + "/api/v1/chat/consent", { headers: authHeaders() })
            .then(r => r.ok ? r.json() : { consented: false })
            .then(data => { consentStatus = !!data.consented; return consentStatus; })
            .catch(() => { consentStatus = false; return false; });
    }

    function updateConsent(consented) {
        return fetch(apiBase() + "/api/v1/chat/consent", {
            method: "PUT",
            headers: authHeaders(),
            body: JSON.stringify({ consented: consented })
        })
        .then(r => r.ok ? r.json() : { consented: false })
        .then(data => { consentStatus = !!data.consented; return consentStatus; })
        .catch(() => { consentStatus = false; return false; });
    }

    function init() {
        const toggle = document.createElement("button");
        toggle.className = "chatbox-toggle";
        toggle.setAttribute("aria-label", "Mở trợ lý FoodAI");
        toggle.innerHTML = '<img src="images/chat-icon.png" alt="FoodAI Chat">';
        toggle.style.display = isLoggedIn() ? "" : "none";
        document.body.appendChild(toggle);

        window.addEventListener("storage", () => {
            toggle.style.display = isLoggedIn() ? "" : "none";
            if (!isLoggedIn()) { chatOpen = false; container.classList.remove("open"); consentStatus = null; }
        });
        const tokenCheck = setInterval(() => {
            toggle.style.display = isLoggedIn() ? "" : "none";
            if (!isLoggedIn() && chatOpen) { chatOpen = false; container.classList.remove("open"); consentStatus = null; }
        }, 2000);

        const container = document.createElement("div");
        container.className = "chatbox-container";
        container.innerHTML = `
            <div class="chatbox-header">
                <img src="images/chat-icon.png" alt="">
                <div class="chatbox-header-text">
                    <div class="chatbox-header-title">Trợ lý FoodAI</div>
                    <div class="chatbox-header-sub">Tư vấn ẩm thực & dinh dưỡng</div>
                </div>
                <button class="chatbox-consent-toggle" aria-label="Quản lý quyền AI" title="Quản lý quyền truy cập dữ liệu">🔒</button>
                <button class="chatbox-close" aria-label="Đóng">&times;</button>
            </div>
            <div class="chatbox-consent-banner" id="chatbox-consent-banner" style="display:none;">
                <div class="consent-content">
                    <strong>Trợ lý AI cá nhân hóa</strong>
                    <p>Cho phép trợ lý FoodAI truy cập nhật ký ăn uống, hồ sơ dinh dưỡng và mục tiêu sức khỏe của bạn để tư vấn chính xác hơn.</p>
                    <ul>
                        <li>Dữ liệu chỉ dùng trong phiên chat, không chia sẻ bên thứ ba</li>
                        <li>Bạn có thể tắt bất kỳ lúc nào</li>
                    </ul>
                    <div class="consent-actions">
                        <button class="consent-accept">Đồng ý</button>
                        <button class="consent-skip">Bỏ qua</button>
                    </div>
                </div>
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
        const consentBanner = container.querySelector("#chatbox-consent-banner");
        const consentAccept = container.querySelector(".consent-accept");
        const consentSkip = container.querySelector(".consent-skip");
        const consentToggleBtn = container.querySelector(".chatbox-consent-toggle");

        function updateConsentIcon() {
            consentToggleBtn.textContent = consentStatus ? "🔓" : "🔒";
            consentToggleBtn.title = consentStatus
                ? "AI đang truy cập dữ liệu cá nhân — nhấn để tắt"
                : "AI chưa truy cập dữ liệu cá nhân — nhấn để bật";
        }

        function showConsentBanner() {
            consentBanner.style.display = "";
            messagesEl.style.display = "none";
            container.querySelector(".chatbox-input-area").style.display = "none";
        }

        function hideConsentBanner() {
            consentBanner.style.display = "none";
            messagesEl.style.display = "";
            container.querySelector(".chatbox-input-area").style.display = "";
        }

        consentAccept.addEventListener("click", () => {
            updateConsent(true).then(() => {
                hideConsentBanner();
                updateConsentIcon();
                appendMsg(messagesEl, "Đã bật tư vấn cá nhân! Tôi có thể trả lời về nhật ký ăn uống, calo và mục tiêu dinh dưỡng của bạn.", "bot");
            });
        });

        consentSkip.addEventListener("click", () => {
            hideConsentBanner();
            consentStatus = false;
            updateConsentIcon();
        });

        consentToggleBtn.addEventListener("click", () => {
            if (consentStatus) {
                updateConsent(false).then(() => {
                    updateConsentIcon();
                    appendMsg(messagesEl, "Đã tắt truy cập dữ liệu cá nhân. Tôi vẫn có thể tư vấn ẩm thực chung.", "bot");
                });
            } else {
                showConsentBanner();
            }
        });

        toggle.addEventListener("click", () => {
            chatOpen = !chatOpen;
            container.classList.toggle("open", chatOpen);
            if (chatOpen) {
                if (consentStatus === null) {
                    fetchConsent().then(consented => {
                        updateConsentIcon();
                        if (!consented) {
                            showConsentBanner();
                        } else {
                            hideConsentBanner();
                        }
                        inputEl.focus();
                    });
                } else {
                    inputEl.focus();
                }
            }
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

        makeDraggable(toggle, toggle);
        makeDraggable(container, container.querySelector(".chatbox-header"));
    }

    function makeDraggable(el, handle) {
        let dragging = false, startX, startY, origX, origY, moved;

        function onStart(e) {
            const ev = e.touches ? e.touches[0] : e;
            dragging = true;
            moved = false;
            startX = ev.clientX;
            startY = ev.clientY;
            const rect = el.getBoundingClientRect();
            origX = rect.left;
            origY = rect.top;
            el.style.transition = "none";
            e.preventDefault();
        }

        function onMove(e) {
            if (!dragging) return;
            const ev = e.touches ? e.touches[0] : e;
            const dx = ev.clientX - startX;
            const dy = ev.clientY - startY;
            if (Math.abs(dx) > 3 || Math.abs(dy) > 3) moved = true;
            if (!moved) return;
            let newX = origX + dx;
            let newY = origY + dy;
            newX = Math.max(0, Math.min(window.innerWidth - el.offsetWidth, newX));
            newY = Math.max(0, Math.min(window.innerHeight - el.offsetHeight, newY));
            el.style.position = "fixed";
            el.style.left = newX + "px";
            el.style.top = newY + "px";
            el.style.right = "auto";
            el.style.bottom = "auto";
        }

        function onEnd() {
            dragging = false;
            el.style.transition = "";
            if (moved) {
                handle._dragMoved = true;
                setTimeout(() => { handle._dragMoved = false; }, 0);
            }
        }

        handle.addEventListener("mousedown", onStart);
        document.addEventListener("mousemove", onMove);
        document.addEventListener("mouseup", onEnd);
        handle.addEventListener("touchstart", onStart, { passive: false });
        document.addEventListener("touchmove", onMove, { passive: false });
        document.addEventListener("touchend", onEnd);

        if (handle === el) {
            el.addEventListener("click", (e) => {
                if (handle._dragMoved) { e.stopImmediatePropagation(); e.preventDefault(); }
            }, true);
        }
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

        const body = JSON.stringify({
            message: text.substring(0, MAX_MSG),
            history: history.slice(-HISTORY_LIMIT)
        });

        const controller = new AbortController();
        const timeout = setTimeout(() => controller.abort(), 12000);

        fetch(apiBase() + "/api/v1/chat/food-assistant", {
            method: "POST",
            headers: authHeaders(),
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
