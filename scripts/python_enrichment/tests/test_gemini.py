from gemini import json_config


def test_requests_json_with_the_system_prompt():
    config = json_config("be brief")
    assert config.response_mime_type == "application/json"
    assert config.system_instruction == "be brief"


def test_all_four_safety_filters_are_off():
    # Dictionary words can be vulgar; a blocked response would silently lose a whole range.
    settings = json_config("x").safety_settings
    assert len(settings) == 4
    assert {str(s.threshold.value) for s in settings} == {"BLOCK_NONE"}
    assert len({s.category for s in settings}) == 4
