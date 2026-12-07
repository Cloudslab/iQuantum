#!/usr/bin/env bash
# Tests an installed iQuantum2 end to end, the way a user runs it.
#
#   packaging/test-installed.sh <iquantum2 command> [--studio <studio command>] [--no-twins] [--quick]
#
# Every check uses its own iQuantum2 home and a QPUTWIN_URL where nothing answers, so the QPUTwin that comes with the
# installation is the one that starts. --studio also opens the Studio window (needs a display), --no-twins skips the
# QPUTwin checks and --quick skips running all 114 examples.

set -u

IQ=${1:?usage: test-installed.sh <iquantum2 command> [--studio <command>] [--no-twins] [--quick]}
shift
STUDIO=""
TWINS=1
FULL=1
while [ $# -gt 0 ]; do
    case "$1" in
        --studio) STUDIO=$2; shift 2 ;;
        --no-twins) TWINS=0; shift ;;
        --quick) FULL=0; shift ;;
        *) echo "unknown option $1" >&2; exit 2 ;;
    esac
done

native() {   # a path as the installed programs expect it (Windows paths under Git Bash)
    if command -v cygpath >/dev/null 2>&1; then cygpath -w "$1"; else printf '%s' "$1"; fi
}

T=$(mktemp -d)
WORK="$T/work"
mkdir -p "$WORK"
export IQUANTUM2_HOME
IQUANTUM2_HOME=$(native "$T/home")
HOME_DIR="$T/home"
export QPUTWIN_URL=http://127.0.0.1:8799
cd "$WORK" || exit 2
PASS=0
FAIL=0
FAILED=()

pass() { PASS=$((PASS + 1)); printf 'PASS  %s\n' "$1"; }
fail() {
    FAIL=$((FAIL + 1)); FAILED+=("$1"); printf 'FAIL  %s\n' "$1"
    [ -n "${2:-}" ] && [ -f "$2" ] && tail -n 40 "$2" | sed 's/^/      | /'
}
# run NAME CMD...: runs a command, keeps its output in $T/NAME.log and its exit code in RC
run() {
    local name=$1; shift
    local start=$SECONDS
    "$@" > "$T/$name.log" 2>&1
    RC=$?
    printf '      %-28s exit %d, %ds\n' "$name" "$RC" $((SECONDS - start))
}
has() { grep -q -- "$2" "$T/$1.log"; }

echo "Testing $IQ (home $IQUANTUM2_HOME)"

run help "$IQ" help
[ $RC -eq 0 ] && has help "iQuantum2 launcher" && pass "help prints the launcher's usage" || fail "help" "$T/help.log"

run list "$IQ" list
n=$(grep -c '^  [A-Za-z]' "$T/list.log")
[ $RC -eq 0 ] && [ "$n" -eq 114 ] && pass "list shows all 114 examples" || fail "list shows $n examples" "$T/list.log"

ls "$HOME_DIR"/dataset/iquantum/IBMQTopologies/ibm_*_calibrations_*.csv >/dev/null 2>&1 \
    && [ -f "$HOME_DIR/scenarios/full-stack.yaml" ] && [ -f "$HOME_DIR/qputwin/pyproject.toml" ] \
    && [ -d "$HOME_DIR/output" ] && pass "the per-user home holds the datasets, scenarios and QPUTwin" \
    || { ls -R "$HOME_DIR" | head -40 > "$T/home.log"; fail "per-user home" "$T/home.log"; }

echo "# edited" >> "$HOME_DIR/scenarios/quantum-cloud.yaml"
run relaunch "$IQ" list
[ $RC -eq 0 ] && tail -n 1 "$HOME_DIR/scenarios/quantum-cloud.yaml" | grep -q '# edited' \
    && pass "a second launch keeps the user's scenario edits" || fail "scenario edits kept" "$T/relaunch.log"

run simulate "$IQ" simulate "$(native "$HOME_DIR/scenarios/quantum-cloud.yaml")"
out="$WORK/output/quantum-cloud"
[ $RC -eq 0 ] && [ -s "$out/report.pdf" ] && head -c 4 "$out/report.pdf" | grep -q '%PDF' \
    && [ -s "$out/results.csv" ] && [ -s "$out/summary.json" ] && ls "$out"/figures/*.svg >/dev/null 2>&1 \
    && pass "simulate writes the PDF report, figures and data next to the user" || fail "simulate" "$T/simulate.log"

run relative "$IQ" simulate ../home/scenarios/repeater-mesh.yaml --out rel-out --no-pdf
[ $RC -eq 0 ] && [ -s "$WORK/rel-out/results.csv" ] && pass "relative scenario and output paths follow the user's folder" \
    || fail "relative paths" "$T/relative.log"

run qkd "$IQ" run QkdAttackExample
[ $RC -eq 0 ] && has qkd "LEAKED" && has qkd "SECURE" && pass "QkdAttackExample: the audit flags the PNS attack" \
    || fail "QkdAttackExample" "$T/qkd.log"

run iquantum "$IQ" run iQuantumExample1
[ $RC -eq 0 ] && pass "iQuantumExample1 reads the IBM calibration dataset" || fail "iQuantumExample1" "$T/iquantum.log"

run network "$IQ" run QuantumNetworkExample1
[ $RC -eq 0 ] && pass "QuantumNetworkExample1 runs" || fail "QuantumNetworkExample1" "$T/network.log"

run planetlab "$IQ" run PlanetLabRunnerConsole
[ $RC -eq 0 ] && pass "a CloudSim PlanetLab example reads its traces from the jar" || fail "PlanetLab" "$T/planetlab.log"

if [ $TWINS -eq 1 ]; then
    run setup "$IQ" setup
    [ $RC -eq 0 ] && has setup "QPUTwin: installed" && pass "setup installs QPUTwin with the bundled uv" \
        || fail "setup" "$T/setup.log"

    run twin "$IQ" run QPUTwinExample1
    [ $RC -eq 0 ] && has twin "Starting the bundled QPUTwin" && has twin "All QTasks succeeded: true" \
        && pass "QPUTwinExample1 runs GHZ-5 on all seven bundled twins" || fail "QPUTwinExample1" "$T/twin.log"

    run fullstack "$IQ" simulate "$(native "$HOME_DIR/scenarios/full-stack.yaml")" --out full
    [ $RC -eq 0 ] && [ -s "$WORK/full/report.pdf" ] && has fullstack "Starting the bundled QPUTwin" \
        && pass "the full-stack scenario runs with twins, faults, QEC and QKD" || fail "full-stack" "$T/fullstack.log"
fi

TOUR=$(native "$T/tour")
run tour env JAVA_OPTS="-Dstudio.tour=$TOUR" "$IQ" gui
labs=$(grep -c '^OK lab .*:' "$T/tour.log")
skipped=$(grep -c '^SKIPPED' "$T/tour.log")
if [ $RC -eq 0 ] && has tour "OK the run succeeds" && has tour "OK the example ends with code 0" && [ "$labs" -ge 10 ] \
    && { [ $TWINS -eq 0 ] || [ "$skipped" -eq 0 ]; }; then
    pass "Studio: every screen works ($(grep -c '^OK' "$T/tour.log") checks, $labs lab experiments, $skipped skipped)"
else
    fail "Studio tour ($labs lab experiments, $skipped skipped)" "$T/tour.log"
fi

if [ -n "$STUDIO" ]; then
    "$STUDIO" > "$T/studio.log" 2>&1 &
    pid=$!
    found=0
    for _ in $(seq 1 90); do
        if xwininfo -root -tree 2>/dev/null | grep -q '"iQuantum2 Studio'; then found=1; break; fi
        sleep 1
    done
    if [ $found -eq 1 ]; then
        sleep 3
        command -v import >/dev/null 2>&1 && import -window root "$T/studio-window.png" 2>/dev/null
        pass "the Studio launcher opens the iQuantum2 Studio window"
    else
        fail "Studio window" "$T/studio.log"
    fi
    kill "$pid" 2>/dev/null
    wait "$pid" 2>/dev/null
fi

if [ $FULL -eq 1 ]; then
    run runall "$IQ" run-all --timeout 900
    # ContainerOverbooking fails in upstream CloudSim as well (see the testing guide); nothing else may fail
    summary=$(grep 'examples ran successfully' "$T/runall.log")
    others=$(grep -E '^  \S+ (FAILED|TIMEOUT)' "$T/runall.log" | grep -vc 'container.ContainerOverbooking ')
    [ -n "$summary" ] && [ "$others" -eq 0 ] && pass "run-all: $summary, only the known CloudSim failure" \
        || fail "run-all: $summary" "$T/runall.log"
fi

echo
echo "$PASS passed, $FAIL failed (logs in $T)"
for f in "${FAILED[@]+"${FAILED[@]}"}"; do echo "  failed: $f"; done
[ -n "${IQ_TEST_ARTIFACTS:-}" ] && mkdir -p "$IQ_TEST_ARTIFACTS" && cp -R "$T"/*.log "$T"/*.png "$IQ_TEST_ARTIFACTS"/ 2>/dev/null
[ $FAIL -eq 0 ]
