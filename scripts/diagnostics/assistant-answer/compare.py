#!/usr/bin/env python3
"""One-off source-path comparison: python3 scripts/diagnostics/assistant-answer/compare.py BASE.

Reads BASE through git show and the result from the working tree. Counts explicit
Java source sites in fixed, named regions; this is deliberately not a Java parser,
allocation benchmark, timing experiment, or proof of behavior. Unknown shapes
fail rather than silently produce an attractive comparison. No build/downloads.
"""
import json
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[3]
APP = "app/src/main/java/de/thonktank/autosecretary/"
FILES = {
    "prompt": APP + "agent/AssistantPrompt.java",
    "codec": APP + "agent/AgentJsonCodec.java",
    "bundled": APP + "agent/BundledAssistant.java",
    "conversation": APP + "presentation/secretary/SecretaryConversation.java",
}


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True)


def region(source, start, end):
    if source.count(start) != 1:
        raise ValueError(f"Expected exactly one region start: {start!r}")
    tail = source.split(start, 1)[1]
    if tail.count(end) != 1:
        raise ValueError(f"Expected exactly one following region end: {end!r}")
    return tail.split(end, 1)[0]


def inspect(sources):
    prompt, codec, bundled, conversation = (sources[key] for key in FILES)
    answer = region(bundled, "@Override public synchronized String answer(",
                    "        } catch (IllegalStateException inferenceFailed)")
    request = region(conversation, "private void requestReply(", "    public void confirm(")
    # Each source site is counted, not a dynamic call. The two serialization sites
    # belong to mutually exclusive direct-Today and model-answer return branches.
    return {
        "answer_envelope_builder_sites": prompt.count('.put("contractVersion", 1).put("message", message)'),
        "direct_today_envelope_serialization_sites": answer.count("return today.toString();"),
        "model_answer_envelope_serialization_sites": answer.count("return prompt.response(new JSONObject(output)).toString();"),
        "conversation_envelope_decode_sites": request.count("codec.response(inference.answer(history, day, token))"),
        "turn_dto_definitions": codec.count("public static final class Turn {"),
        "legacy_proposal_encode_sites_in_new_reply": request.count("codec.proposal(turn.proposal)"),
        "review_encode_sites_in_new_reply": request.count("ReviewCodec.encode(review)"),
        "native_model_json_parse_sites": answer.count("new JSONObject(output)"),
    }


def main():
    if len(sys.argv) != 2:
        raise ValueError(__doc__.splitlines()[0])
    base = git("rev-parse", "--verify", sys.argv[1] + "^{commit}").strip()
    before = {key: git("show", f"{base}:{path}") for key, path in FILES.items()}
    after = {key: (ROOT / path).read_text(encoding="utf-8") for key, path in FILES.items()}
    old, new = inspect(before), inspect(after)
    expected_before = dict.fromkeys(old, 1)
    expected_after = dict.fromkeys(new, 0)
    expected_after.update(review_encode_sites_in_new_reply=1, native_model_json_parse_sites=1)
    if old != expected_before or new != expected_after:
        raise ValueError(f"Unexpected source shape: before={old}, after={new}")

    # Compare the entire persistent codec remainder, not just public signatures:
    # both overloads, all nested serializers/decoders and their validation remain.
    persistent_start = "    public String proposal(AgentTaskChangeSet value) {"
    for source in (before["codec"], after["codec"]):
        if source.count(persistent_start) != 1:
            raise ValueError("Persistent proposal codec boundary is ambiguous")
    persistent_unchanged = (before["codec"].split(persistent_start, 1)[1]
                            == after["codec"].split(persistent_start, 1)[1])
    grammar_unchanged = (region(before["prompt"], "    static final String GRAMMAR =", "    private static final String SYSTEM =")
                         == region(after["prompt"], "    static final String GRAMMAR =", "    private static final String SYSTEM ="))
    if not persistent_unchanged or not grammar_unchanged:
        raise ValueError("Persistent proposal codec or native grammar changed")
    print(json.dumps({
        "base_commit": base,
        "result": "working-tree",
        "result_head_commit": git("rev-parse", "HEAD").strip(),
        "files": FILES,
        "source_sites": {name: {"before": old[name], "after": new[name]} for name in old},
        "unchanged": {"entire_persistent_proposal_codec": persistent_unchanged,
                      "native_model_grammar": grammar_unchanged},
        "limits": ["Exact source-site counts, not dynamic invocation counts.",
                   "No runtime, heap allocation or device performance measured.",
                   "Text validation, saved proposals and conversation behavior require separate tests."],
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, subprocess.SubprocessError) as error:
        sys.exit(f"Comparison failed: {error}")
