package com.example.data

enum class AiProvider(val displayName: String, val defaultModel: String) {
  GEMINI("Google Gemini", "gemini-3.5-flash"),
  OPENAI("OpenAI (ChatGPT)", "gpt-4o"),
  ANTHROPIC("Anthropic (Claude)", "claude-3-7-sonnet-20250219"),
  DEEPSEEK("DeepSeek", "deepseek-chat"),
  CUSTOM_COMPATIBLE("Custom OpenAI-Compatible", "default")
}
