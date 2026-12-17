const isLocal = ["localhost", "127.0.0.1"].includes(
    window.location.hostname
);

window.FoodAIConfig = Object.freeze({
    apiBaseUrl: (
        window.FOODAI_API_BASE_URL ||
        (isLocal
            ? "http://localhost:8080"
            : "https://foodai-boxr.onrender.com")
    ).replace(/\/+$/, ""),
    requestTimeoutMs: 90000
});