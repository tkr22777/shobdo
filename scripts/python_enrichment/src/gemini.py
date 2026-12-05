"""gemini.py — shared Gemini client and a one-call JSON helper.

Sanity check (one tiny request, no dictionary data):
    poetry run python src/gemini.py
"""

from google import genai
from google.genai import types

from config import settings

_HARM_CATEGORIES = [
    "HARM_CATEGORY_HARASSMENT",
    "HARM_CATEGORY_HATE_SPEECH",
    "HARM_CATEGORY_SEXUALLY_EXPLICIT",
    "HARM_CATEGORY_DANGEROUS_CONTENT",
]


def make_client() -> genai.Client:
    """180s per request (thinking models are slow); 429/5xx are retried with backoff."""
    return genai.Client(
        api_key=settings.GEMINI_API_KEY,
        http_options=types.HttpOptions(
            timeout=180_000,
            retry_options=types.HttpRetryOptions(
                attempts=5,
                initial_delay=10,
                max_delay=60,
                http_status_codes=[429, 500, 503, 504],
            ),
        ),
    )


def json_config(system_prompt: str) -> types.GenerateContentConfig:
    """JSON output, safety filters off (dictionary words can be vulgar)."""
    return types.GenerateContentConfig(
        system_instruction=system_prompt,
        response_mime_type="application/json",
        safety_settings=[
            types.SafetySetting(category=c, threshold="BLOCK_NONE")
            for c in _HARM_CATEGORIES
        ],
    )


def ask_json_with_usage(
    client: genai.Client, system_prompt: str, user_prompt: str
) -> tuple[str, dict]:
    """One request; returns (raw JSON text, usage). Usage holds the token counts the API
    reports (prompt, output, thoughts, total) and the finish reason, e.g. MAX_TOKENS."""
    response = client.models.generate_content(
        model=settings.GEMINI_MODEL,
        contents=user_prompt,
        config=json_config(system_prompt),
    )
    meta = response.usage_metadata
    candidates = response.candidates or []
    usage = {
        "prompt_tokens": getattr(meta, "prompt_token_count", None),
        "output_tokens": getattr(meta, "candidates_token_count", None),
        "thoughts_tokens": getattr(meta, "thoughts_token_count", None),
        "total_tokens": getattr(meta, "total_token_count", None),
        "finish_reason": (
            getattr(candidates[0].finish_reason, "name", None) if candidates else None
        ),
    }
    return response.text or "", usage


def ask_json(client: genai.Client, system_prompt: str, user_prompt: str) -> str:
    """One request; returns the raw JSON text (empty string if the model returned none)."""
    return ask_json_with_usage(client, system_prompt, user_prompt)[0]


if __name__ == "__main__":
    client = make_client()
    model = client.models.get(model=settings.GEMINI_MODEL)
    print(f"model found: {model.name}")
    print("reply:", ask_json(client, "Reply with JSON only.", 'Return {"ok": true}'))
