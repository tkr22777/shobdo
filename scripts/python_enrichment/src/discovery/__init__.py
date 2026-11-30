# discovery — range-based lexical gap discovery pipeline
#
# Modules:
#   ranges.py                — NFC + code-point ordering, contiguous half-open ranges, partition check
#   generate_prefix_sets.py  — cut the local dictionary into gap-free ranges
#   query_prefix_sets.py     — query an LLM per range to find missing words
#
# Run from scripts/python_enrichment/ (local dataset only):
#   poetry run python src/discovery/generate_prefix_sets.py --set-size 8 --preview 2
#   poetry run python src/discovery/generate_prefix_sets.py
#   poetry run python src/discovery/query_prefix_sets.py --preview-prompt 0
