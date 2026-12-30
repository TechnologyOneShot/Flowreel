Logs of the Phase 7D verification, taken from a FRESH extraction of the delivered ZIP (not from the working tree).

st_*.txt                 each script's own self-test
mutation_rerun_*.txt     the original bugs deliberately re-introduced into copies: tests are EXPECTED to fail there
                         (8 + 9 = 17 red; none outside the mutated areas)
compile_diff_triage_sensitivity_suspend_bug_reintroduced.txt
                         the one real compile error found by review, deliberately put back: this log is EXPECTED to say FAIL
Every other file is a plain run of a check on the delivered tree; PASS / PARTIAL / SKIPPED are as described in scripts/README.md.
