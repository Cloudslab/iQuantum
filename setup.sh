#!/usr/bin/env bash
# Sets up iQuantum2 on Linux and macOS, from a fresh clone to a checked installation:
#   1. checks the prerequisites (JDK 21 or newer, Git, uv, curl or wget, unzip) and installs the missing ones with
#      the system's package manager (apt, dnf, yum, pacman, zypper, apk or Homebrew), after asking;
#   2. fetches the bundled QPUTwin (the qputwin/ git submodule);
#   3. builds iQuantum2 with the Maven Wrapper (no Maven installation needed);
#   4. installs QPUTwin's Python environment with uv;
#   5. checks the result: lists the examples, simulates a scenario and runs a circuit on a QPUTwin twin.
#
# Usage: ./setup.sh [--yes] [--with-tests] [--no-qputwin] [--no-check] [--help]
# Windows: use setup.cmd (or setup.ps1) instead.

set -Eeuo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
readonly ROOT
readonly LOG="$ROOT/output/setup.log"
readonly MIN_JAVA=21

YES=0
TESTS=0
QPUTWIN=1
CHECK=1
OS=""
PM=""
SUDO=""

usage() {
    cat <<'EOF'
Sets up iQuantum2 on Linux and macOS: prerequisites, the bundled QPUTwin, the build and a check.

Usage: ./setup.sh [options]

  --yes          install missing prerequisites without asking
  --with-tests   run the full test suite while building (several minutes)
  --no-qputwin   skip QPUTwin (scenarios with twins and the QPUTwin examples will not run)
  --no-check     skip the final check
  -h, --help     show this help

Prerequisites: JDK 21 or newer, Git, uv, curl or wget, and unzip. Missing ones are installed with the
system's package manager (apt, dnf, yum, pacman, zypper, apk or Homebrew) after you confirm, using sudo where
needed. Maven is not needed: the build uses the Maven Wrapper (./mvnw). A log is written to output/setup.log.
EOF
}

# ------------------------------------------------------------------------------------------------- output
if [[ -t 1 ]]; then
    BOLD=$'\033[1m' DIM=$'\033[2m' RED=$'\033[31m' GREEN=$'\033[32m' YELLOW=$'\033[33m' RESET=$'\033[0m'
else
    BOLD="" DIM="" RED="" GREEN="" YELLOW="" RESET=""
fi

log() { printf '%s\n' "$*" >>"$LOG"; }
step() {
    printf '\n%s==> %s%s\n' "$BOLD" "$*" "$RESET"
    log "==> $*"
}
info() {
    printf '    %s\n' "$*"
    log "    $*"
}
ok() {
    printf '    %s%s%s\n' "$GREEN" "$*" "$RESET"
    log "    OK $*"
}
warn() {
    printf '    %s%s%s\n' "$YELLOW" "$*" "$RESET" >&2
    log "    WARN $*"
}
die() {
    printf '\n%sSetup stopped: %s%s\n' "$RED" "$*" "$RESET" >&2
    log "ERROR $*"
    printf '%sThe log is in %s%s\n' "$DIM" "$LOG" "$RESET" >&2
    exit 1
}

on_error() {
    local code=$? line=$1
    printf '\n%sSetup stopped at line %s (exit code %s).%s The log is in %s\n' "$RED" "$line" "$code" "$RESET" \
        "$LOG" >&2
    exit "$code"
}
trap 'on_error $LINENO' ERR

# Runs a command with its output sent to the log; prints the end of the log when it fails.
run() {
    log "\$ $*"
    if ! "$@" >>"$LOG" 2>&1; then
        warn "failed: $*"
        tail -n 20 "$LOG" | sed 's/^/      /' >&2
        return 1
    fi
}

confirm() {
    [[ $YES -eq 1 ]] && return 0
    local answer=""
    if [[ -r /dev/tty ]]; then
        read -r -p "    $1 [Y/n] " answer </dev/tty || answer="n"
    else
        warn "no terminal to ask; rerun with --yes to install automatically"
        return 1
    fi
    [[ -z $answer || $answer =~ ^[Yy] ]]
}

have() { command -v "$1" >/dev/null 2>&1; }

# ------------------------------------------------------------------------------------------------- platform
detect_platform() {
    case "$(uname -s)" in
        Linux) OS="linux" ;;
        Darwin) OS="macos" ;;
        *) die "this script is for Linux and macOS; on Windows run setup.cmd" ;;
    esac
    if [[ $OS == macos ]]; then
        have brew && PM="brew"
        local prefix
        for prefix in /opt/homebrew /usr/local; do
            if [[ -z $PM && -x $prefix/bin/brew ]]; then
                PATH="$prefix/bin:$PATH"
                PM="brew"
            fi
        done
    else
        local candidate
        for candidate in apt-get dnf yum pacman zypper apk; do
            if have "$candidate"; then
                PM="$candidate"
                break
            fi
        done
    fi
    if [[ $EUID -ne 0 && $PM != brew ]] && have sudo; then
        SUDO="sudo"
    fi
    local distro="$OS"
    if [[ -r /etc/os-release ]]; then
        # shellcheck disable=SC1091
        distro="$(. /etc/os-release && printf '%s' "${PRETTY_NAME:-$OS}")"
    elif [[ $OS == macos ]]; then
        distro="macOS $(sw_vers -productVersion 2>/dev/null || true)"
    fi
    info "System: $distro ($(uname -m)), package manager: ${PM:-none found}"
}

# Installs a package with the system's package manager. Arguments: a description, then the package name for apt,
# dnf/yum, pacman, zypper, apk and Homebrew (empty when that manager has none).
pkg_install() {
    local what=$1 pkg=""
    case "$PM" in
        apt-get) pkg=$2 ;;
        dnf | yum) pkg=$3 ;;
        pacman) pkg=$4 ;;
        zypper) pkg=$5 ;;
        apk) pkg=$6 ;;
        brew) pkg=$7 ;;
        *) return 1 ;;
    esac
    [[ -n $pkg ]] || return 1
    confirm "Install $what ($PM install $pkg)?" || return 1
    info "Installing $pkg with $PM (this may ask for your password)"
    # SUDO is empty when not needed, so it is left unquoted on purpose
    # shellcheck disable=SC2086
    case "$PM" in
        apt-get)
            run $SUDO apt-get update -qq
            run $SUDO env DEBIAN_FRONTEND=noninteractive apt-get install -y -qq "$pkg"
            ;;
        dnf | yum) run $SUDO "$PM" install -y "$pkg" ;;
        pacman) run $SUDO pacman -S --needed --noconfirm "$pkg" ;;
        zypper) run $SUDO zypper --non-interactive install "$pkg" ;;
        apk) run $SUDO apk add "$pkg" ;;
        brew) run brew install "$pkg" ;;
    esac
}

# ------------------------------------------------------------------------------------------------- prerequisites
# Arguments: the command, a description, then the package names as for pkg_install.
ensure_tool() {
    local tool=$1 what=$2
    shift 2
    if have "$tool"; then
        ok "$what: $(command -v "$tool")"
        return 0
    fi
    pkg_install "$what" "$@" || true
    have "$tool" || die "$what is missing; install it and run ./setup.sh again"
    ok "$what: $(command -v "$tool")"
}

# Prints the major version of a javac binary, or nothing.
javac_major() {
    local out
    out="$("$1" -version 2>&1 || true)"
    if [[ $out =~ javac[[:space:]]+([0-9]+)(\.([0-9]+))? ]]; then
        if [[ ${BASH_REMATCH[1]} == 1 ]]; then
            printf '%s' "${BASH_REMATCH[3]}"
        else
            printf '%s' "${BASH_REMATCH[1]}"
        fi
    fi
}

# Finds a JDK (with javac) of version MIN_JAVA or newer and points JAVA_HOME and PATH at it.
find_jdk() {
    local candidates=() c major home prefix
    [[ -n ${JAVA_HOME:-} ]] && candidates+=("$JAVA_HOME/bin/javac")
    have javac && candidates+=("$(command -v javac)")
    if [[ $OS == macos ]]; then
        home="$(/usr/libexec/java_home -v "$MIN_JAVA+" 2>/dev/null || true)"
        [[ -n $home ]] && candidates+=("$home/bin/javac")
        for prefix in /opt/homebrew /usr/local; do
            candidates+=("$prefix/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home/bin/javac")
            candidates+=("$prefix/opt/openjdk/libexec/openjdk.jdk/Contents/Home/bin/javac")
        done
    else
        for c in /usr/lib/jvm/*/bin/javac /usr/java/*/bin/javac /opt/java/*/bin/javac; do
            [[ -e $c ]] && candidates+=("$c")
        done
    fi
    for c in "${candidates[@]}"; do
        [[ -x $c ]] || continue
        c="$(readlink -f "$c" 2>/dev/null || printf '%s' "$c")"
        major="$(javac_major "$c")"
        if [[ -n $major && $major -ge $MIN_JAVA ]]; then
            JAVA_HOME="$(cd "$(dirname "$c")/.." && pwd)"
            PATH="$JAVA_HOME/bin:$PATH"
            export JAVA_HOME PATH
            ok "JDK $major: $JAVA_HOME"
            return 0
        fi
    done
    return 1
}

ensure_jdk() {
    find_jdk && return 0
    warn "no JDK $MIN_JAVA or newer found (a JRE without javac is not enough)"
    pkg_install "a JDK $MIN_JAVA" openjdk-21-jdk java-21-openjdk-devel jdk21-openjdk java-21-openjdk-devel \
        openjdk21-jdk openjdk@21 || true
    find_jdk && return 0
    die "install a JDK $MIN_JAVA or newer (https://adoptium.net/temurin/releases/?version=21) and run ./setup.sh again"
}

uv_path() {
    local c
    for c in "$(command -v uv 2>/dev/null || true)" "$HOME/.local/bin/uv" "$HOME/.cargo/bin/uv"; do
        if [[ -n $c && -x $c ]]; then
            printf '%s' "$c"
            return 0
        fi
    done
    return 1
}

ensure_uv() {
    local uv
    if uv="$(uv_path)"; then
        PATH="$(dirname "$uv"):$PATH"
        ok "uv: $uv ($("$uv" --version 2>/dev/null || true))"
        return 0
    fi
    if [[ $PM == brew ]]; then
        pkg_install "uv" "" "" "" "" "" uv || true
    elif confirm "Install uv with its official installer (https://astral.sh/uv/install.sh)?"; then
        if have curl; then
            run sh -c 'curl -LsSf https://astral.sh/uv/install.sh | sh'
        else
            run sh -c 'wget -qO- https://astral.sh/uv/install.sh | sh'
        fi
    fi
    uv="$(uv_path)" || die "uv is missing; install it (https://docs.astral.sh/uv/) or run ./setup.sh --no-qputwin"
    PATH="$(dirname "$uv"):$PATH"
    ok "uv: $uv"
}

check_prerequisites() {
    step "Prerequisites"
    if [[ $OS == macos && -z $PM ]]; then
        warn "Homebrew was not found; install it from https://brew.sh to let this script install what is missing"
    fi
    ensure_tool git "Git" git git git git git git
    if have curl || have wget; then
        ok "download tool: $(command -v curl || command -v wget)"
    else
        ensure_tool curl "curl" curl curl curl curl curl curl
    fi
    ensure_tool unzip "unzip" unzip unzip unzip unzip unzip unzip
    ensure_jdk
    if [[ $QPUTWIN -eq 1 ]]; then
        ensure_uv
    fi
}

# ------------------------------------------------------------------------------------------------- iQuantum2
fetch_qputwin() {
    step "QPUTwin source"
    if [[ -f $ROOT/qputwin/pyproject.toml ]]; then
        ok "qputwin/ is present"
    elif [[ -e $ROOT/.git ]]; then
        info "Fetching the qputwin submodule"
        run git -C "$ROOT" submodule update --init qputwin
        ok "qputwin/ fetched"
    else
        info "Not a git checkout: cloning QPUTwin into qputwin/"
        run git clone --depth 1 https://github.com/Cloudslab/QPUTwin.git "$ROOT/qputwin"
        ok "qputwin/ cloned"
    fi
}

build() {
    step "Building iQuantum2 (Maven Wrapper)"
    chmod +x "$ROOT/mvnw" "$ROOT/bin/iquantum2" 2>/dev/null || true
    local args=(-B -q install)
    if [[ $TESTS -eq 0 ]]; then
        args+=(-DskipTests)
        info "about a minute; the first build also downloads Maven and the dependencies"
    else
        info "with every test: several minutes"
    fi
    (cd "$ROOT" && run ./mvnw "${args[@]}") || die "the build failed; the log is in $LOG"
    ok "built modules/iquantum-examples/target/iquantum2-2.0.0.jar"
}

install_qputwin() {
    step "QPUTwin's Python environment (uv)"
    (cd "$ROOT" && run bin/iquantum2 setup) || die "QPUTwin could not be installed; see $LOG"
    ok "QPUTwin is installed; it starts by itself when a run needs it"
}

check_installation() {
    step "Checking the installation"
    local n
    n="$(cd "$ROOT" && bin/iquantum2 list 2>/dev/null | grep -c '^  ' || true)"
    [[ ${n:-0} -gt 0 ]] || die "the launcher does not list any example"
    ok "the launcher lists $n examples"
    (cd "$ROOT" && run bin/iquantum2 simulate scenarios/hybrid-pipeline.yaml --out output/setup-check) ||
        die "simulating scenarios/hybrid-pipeline.yaml failed"
    [[ -s $ROOT/output/setup-check/report.pdf ]] || die "the check scenario wrote no report.pdf"
    ok "a scenario runs and writes its report: output/setup-check/report.pdf"
    if [[ $QPUTWIN -eq 1 ]]; then
        info "running a GHZ circuit on the ionq_forte twin (starts QPUTwin for a few seconds)"
        (cd "$ROOT" && QPUTWIN_TWINS=ionq_forte run bin/iquantum2 run QPUTwinExample1) ||
            die "QPUTwin did not run the circuit; see $LOG and output/qputwin/"
        grep -q 'All QTasks succeeded: true' "$LOG" || die "the circuit did not run on QPUTwin; see $LOG"
        ok "QPUTwin starts and runs circuits on its twins"
    fi
}

summary() {
    printf '\n%s%siQuantum2 is ready.%s\n\n' "$GREEN" "$BOLD" "$RESET"
    cat <<EOF
  cd "$ROOT"
  bin/iquantum2 gui                                    # iQuantum2 Studio, the desktop application
  bin/iquantum2 simulate scenarios/full-stack.yaml     # a scenario with everything, as a PDF report
  bin/iquantum2 list                                   # every example
  bin/iquantum2 run QuantumNetworkExample1             # run one

The user guide is in docs/ (uv run --project docs mkdocs serve, then http://127.0.0.1:8089).
EOF
    if [[ "$(command -v javac 2>/dev/null || true)" != "$JAVA_HOME/bin/javac" ]] ||
        [[ "$(cd "$JAVA_HOME" && pwd)" != "$(cd "$(dirname "$(readlink -f "$(command -v java)")")/.." && pwd)" ]]; then
        printf '\nThe JDK used here is not the first on your PATH. Add this to your shell profile:\n'
        printf '  export JAVA_HOME="%s"\n' "$JAVA_HOME"
        # the line is printed for the user to copy, so it must not expand here
        # shellcheck disable=SC2016
        printf '  export PATH="$JAVA_HOME/bin:$PATH"\n'
    fi
}

main() {
    while [[ $# -gt 0 ]]; do
        case "$1" in
            --yes | -y) YES=1 ;;
            --with-tests) TESTS=1 ;;
            --no-qputwin) QPUTWIN=0 ;;
            --no-check) CHECK=0 ;;
            -h | --help)
                usage
                exit 0
                ;;
            *)
                usage >&2
                exit 2
                ;;
        esac
        shift
    done
    mkdir -p "$ROOT/output"
    : >"$LOG"
    printf '%siQuantum2 setup%s  (log: %s)\n' "$BOLD" "$RESET" "$LOG"
    if [[ $EUID -eq 0 ]]; then
        warn "running as root: iQuantum2 and QPUTwin will be set up for root only"
    fi
    detect_platform
    check_prerequisites
    if [[ $QPUTWIN -eq 1 ]]; then
        fetch_qputwin
    fi
    build
    if [[ $QPUTWIN -eq 1 ]]; then
        install_qputwin
    fi
    if [[ $CHECK -eq 1 ]]; then
        check_installation
    fi
    summary
}

main "$@"
