package io.testloom.llm;

/** AI providers a tester can plug in. OPENAI_COMPATIBLE covers Ollama, Groq, OpenRouter, Azure and similar servers. */
public enum Provider {
    ANTHROPIC("https://api.anthropic.com"),
    OPENAI("https://api.openai.com/v1"),
    GEMINI("https://generativelanguage.googleapis.com"),
    OPENAI_COMPATIBLE(null);

    private final String defaultBaseUrl;

    Provider(String defaultBaseUrl) {
        this.defaultBaseUrl = defaultBaseUrl;
    }

    public String defaultBaseUrl() {
        return defaultBaseUrl;
    }
}
