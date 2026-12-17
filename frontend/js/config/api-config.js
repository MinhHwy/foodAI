const resolveDefaultApiBaseUrl = () => {
	if (typeof window !== "undefined" && window.FOODAI_API_BASE_URL != null && String(window.FOODAI_API_BASE_URL).trim() !== "") {
		return String(window.FOODAI_API_BASE_URL).replace(/\/+$/, "");
	}
	const loc = typeof window !== "undefined" ? window.location : null;
	if (loc && (loc.protocol === "http:" || loc.protocol === "https:") && loc.port !== "3000" && loc.port !== "5173") {
		return "";
	}
	return "http://localhost:8080";
};

window.FoodAIConfig = Object.freeze({
	apiBaseUrl: resolveDefaultApiBaseUrl(),
	requestTimeoutMs: 15000
});
