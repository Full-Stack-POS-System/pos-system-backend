#!/usr/bin/env bash
set -uo pipefail

# ==============================================================================
# Modern POS - Build & Push Docker Images to GHCR
# ==============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
if [[ -f "${SCRIPT_DIR}/docker-compose.yaml" ]]; then
    DEVOPS_DIR="${SCRIPT_DIR}"
else
    DEVOPS_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
fi
# Locate workspace root containing pos-system-backend/ and pos-system/
ROOT_DIR="$(cd "${DEVOPS_DIR}/.." && pwd)"
if [[ ! -f "${ROOT_DIR}/pos-system-backend/Dockerfile" && -f "$(cd "${ROOT_DIR}/.." && pwd)/pos-system-backend/Dockerfile" ]]; then
    ROOT_DIR="$(cd "${ROOT_DIR}/.." && pwd)"
fi
ENV_FILE="${DEVOPS_DIR}/.env"

# Load .env safely (handles values containing spaces even if unquoted)
if [[ -f "${ENV_FILE}" ]]; then
    while IFS= read -r line || [[ -n "${line}" ]]; do
        line="${line%$'\r'}"
        [[ -z "${line}" || "${line}" =~ ^[[:space:]]*# ]] && continue
        if [[ "${line}" =~ ^[[:space:]]*([A-Za-z_][A-Za-z0-9_]*)=(.*)$ ]]; then
            key="${BASH_REMATCH[1]}"
            val="${BASH_REMATCH[2]}"
            if [[ "${val}" =~ ^\"(.*)\"$ || "${val}" =~ ^\'(.*)\'$ ]]; then
                val="${BASH_REMATCH[1]}"
            fi
            export "${key}=${val}"
        fi
    done < "${ENV_FILE}"
fi

# ---- ANSI Colors & Styles ----
RESET="\033[0m"
BOLD="\033[1m"
DIM="\033[2m"

RED="\033[31m"
GREEN="\033[32m"
YELLOW="\033[33m"
BLUE="\033[34m"
MAGENTA="\033[35m"
CYAN="\033[36m"
WHITE="\033[37m"

BRIGHT_RED="\033[91m"
BRIGHT_GREEN="\033[92m"
BRIGHT_YELLOW="\033[93m"
BRIGHT_BLUE="\033[94m"
BRIGHT_MAGENTA="\033[95m"
BRIGHT_CYAN="\033[96m"
BRIGHT_WHITE="\033[97m"

# ---- Defaults ----
GHCR_REGISTRY="${GHCR_REGISTRY:-ghcr.io}"
GHCR_OWNER="${GHCR_OWNER:-sintheng}"
BACKEND_IMAGE_NAME="${BACKEND_IMAGE_NAME:-pos-system-backend}"
FRONTEND_IMAGE_NAME="${FRONTEND_IMAGE_NAME:-pos-system}"
IMAGE_TAG="${IMAGE_TAG:-latest}"
PLATFORM="${PLATFORM:-linux/amd64}"
TARGET="all"
NO_PUSH=false
TAG_LATEST=true

# ---- Usage ----
usage() {
    echo -e "${BOLD}${BRIGHT_CYAN}Modern POS - GHCR Build & Push Script${RESET}"
    echo ""
    echo -e "${BOLD}Usage:${RESET} $0 [options]"
    echo ""
    echo -e "${BOLD}Options:${RESET}"
    echo -e "  ${CYAN}--tag <tag>${RESET}            Image tag (default: ${IMAGE_TAG}; auto-adds git SHA if 'latest')"
    echo -e "  ${CYAN}--owner <owner>${RESET}        GHCR owner/org lowercase (default: ${GHCR_OWNER})"
    echo -e "  ${CYAN}--platform <platform>${RESET}  Target platform (default: ${PLATFORM})"
    echo -e "  ${CYAN}--only <target>${RESET}        Build only: backend | frontend | all (default: all)"
    echo -e "  ${CYAN}--no-latest${RESET}            Do not also tag & push :latest"
    echo -e "  ${CYAN}--no-push${RESET}              Build images locally without pushing to GHCR"
    echo -e "  ${CYAN}-h, --help${RESET}             Show this help message"
    echo ""
    echo -e "${BOLD}Environment (.env):${RESET}"
    echo -e "  ${DIM}GHCR_USERNAME / GHCR_TOKEN (or GITHUB_TOKEN) for automatic docker login${RESET}"
}

# ---- Parse CLI Arguments ----
while [[ $# -gt 0 ]]; do
    case "$1" in
        --tag)
            IMAGE_TAG="$2"
            shift 2
            ;;
        --owner)
            GHCR_OWNER="$2"
            shift 2
            ;;
        --platform)
            PLATFORM="$2"
            shift 2
            ;;
        --only)
            TARGET="$2"
            shift 2
            ;;
        --no-latest)
            TAG_LATEST=false
            shift
            ;;
        --no-push)
            NO_PUSH=true
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo -e "${BRIGHT_RED}✖ Unknown option: $1${RESET}"
            usage
            exit 1
            ;;
    esac
done

# Enforce lowercase owner for GHCR compliance
GHCR_OWNER="$(echo "${GHCR_OWNER}" | tr '[:upper:]' '[:lower:]')"

if [[ "${TARGET}" != "all" && "${TARGET}" != "backend" && "${TARGET}" != "frontend" ]]; then
    echo -e "${BRIGHT_RED}✖ Invalid --only target '${TARGET}'. Use: backend, frontend, or all.${RESET}"
    exit 1
fi

# ---- Helper Functions ----
log_info()    { echo -e "${BRIGHT_CYAN}ℹ${RESET}  $*"; }
log_step()    { echo -e "\n${BOLD}${BRIGHT_BLUE}▶ $*${RESET}"; }
log_success() { echo -e "${BRIGHT_GREEN}✔${RESET}  $*"; }
log_warn()    { echo -e "${BRIGHT_YELLOW}⚠${RESET}  $*"; }
log_error()   { echo -e "${BRIGHT_RED}✖${RESET}  $*"; }

format_duration() {
    local total_sec="$1"
    local mins=$((total_sec / 60))
    local secs=$((total_sec % 60))
    if (( mins > 0 )); then
        printf "%dm %02ds" "${mins}" "${secs}"
    else
        printf "%ds" "${secs}"
    fi
}

get_image_size() {
    local img="$1"
    local bytes
    bytes="$(docker image inspect -f '{{.Size}}' "${img}" 2>/dev/null || echo "")"
    if [[ -n "${bytes}" && "${bytes}" =~ ^[0-9]+$ ]]; then
        awk -v b="${bytes}" 'BEGIN { printf "%.1f MB", b / 1000000 }'
    else
        echo "-"
    fi
}

status_badge() {
    local status="$1"
    case "${status}" in
        PASS) printf "${BOLD}${BRIGHT_GREEN}✔ PASS  ${RESET}" ;;
        FAIL) printf "${BOLD}${BRIGHT_RED}✖ FAIL  ${RESET}" ;;
        SKIP) printf "${BOLD}${BRIGHT_YELLOW}↷ SKIP  ${RESET}" ;;
        *)    printf "${DIM}%-8s${RESET}" "${status}" ;;
    esac
}

# ---- Banner ----
print_banner() {
    local mode_str tag_display
    mode_str="${TARGET} (push: $( [[ "${NO_PUSH}" == "true" ]] && echo "disabled" || echo "enabled" ))"
    if [[ "${TAG_LATEST}" == "true" && "${IMAGE_TAG}" != "latest" ]]; then
        tag_display="${IMAGE_TAG} + latest"
    elif [[ "${TAG_LATEST}" == "true" ]]; then
        tag_display="latest (+ git sha)"
    else
        tag_display="${IMAGE_TAG}"
    fi
    echo ""
    echo -e "${BOLD}${BRIGHT_CYAN}╔══════════════════════════════════════════════════════════════════════════╗${RESET}"
    echo -e "${BOLD}${BRIGHT_CYAN}║${RESET}  ${BOLD}${BRIGHT_WHITE}MODERN POS  •  GHCR IMAGE BUILD & PUSH PIPELINE${RESET}                         ${BOLD}${BRIGHT_CYAN}║${RESET}"
    echo -e "${BOLD}${BRIGHT_CYAN}╠══════════════════════════════════════════════════════════════════════════╣${RESET}"
    printf "${BOLD}${BRIGHT_CYAN}║${RESET}  ${DIM}%-14s${RESET} ${BRIGHT_MAGENTA}%-56s${RESET} ${BOLD}${BRIGHT_CYAN}║${RESET}\n" "Registry:" "${GHCR_REGISTRY}/${GHCR_OWNER}"
    printf "${BOLD}${BRIGHT_CYAN}║${RESET}  ${DIM}%-14s${RESET} ${BRIGHT_YELLOW}%-56s${RESET} ${BOLD}${BRIGHT_CYAN}║${RESET}\n" "Image Tag:" "${tag_display}"
    printf "${BOLD}${BRIGHT_CYAN}║${RESET}  ${DIM}%-14s${RESET} ${BRIGHT_CYAN}%-56s${RESET} ${BOLD}${BRIGHT_CYAN}║${RESET}\n" "Platform:" "${PLATFORM}"
    printf "${BOLD}${BRIGHT_CYAN}║${RESET}  ${DIM}%-14s${RESET} ${BRIGHT_GREEN}%-56s${RESET} ${BOLD}${BRIGHT_CYAN}║${RESET}\n" "Target:" "${mode_str}"
    echo -e "${BOLD}${BRIGHT_CYAN}╚══════════════════════════════════════════════════════════════════════════╝${RESET}"
}

# ---- Pre-flight Checks ----
if ! command -v docker >/dev/null 2>&1; then
    log_error "Docker is not installed or not in PATH."
    exit 1
fi

print_banner

# ---- GHCR Login (isolated DOCKER_CONFIG avoids Docker Desktop credsStore conflicts) ----
TEMP_DOCKER_CONFIG=""
cleanup_docker_config() {
    if [[ -n "${TEMP_DOCKER_CONFIG}" && -d "${TEMP_DOCKER_CONFIG}" ]]; then
        rm -rf "${TEMP_DOCKER_CONFIG}"
    fi
}
trap cleanup_docker_config EXIT

if [[ "${NO_PUSH}" == "false" ]]; then
    log_step "Authenticating with ${GHCR_REGISTRY}"
    TOKEN="${GHCR_TOKEN:-${GITHUB_TOKEN:-}}"
    USERNAME="${GHCR_USERNAME:-${GHCR_OWNER}}"
    if [[ -n "${TOKEN}" ]]; then
        TEMP_DOCKER_CONFIG="$(mktemp -d)"
        if [[ -d "${HOME}/.docker/contexts" ]]; then
            ln -s "${HOME}/.docker/contexts" "${TEMP_DOCKER_CONFIG}/contexts"
        fi
        CURRENT_CTX="$(docker --config "${HOME}/.docker" context show 2>/dev/null || echo "")"
        if [[ -n "${CURRENT_CTX}" ]]; then
            printf '{"currentContext":"%s","auths":{}}\n' "${CURRENT_CTX}" > "${TEMP_DOCKER_CONFIG}/config.json"
        else
            printf '{"auths":{}}\n' > "${TEMP_DOCKER_CONFIG}/config.json"
        fi
        export DOCKER_CONFIG="${TEMP_DOCKER_CONFIG}"

        if echo "${TOKEN}" | docker login "${GHCR_REGISTRY}" -u "${USERNAME}" --password-stdin >/dev/null 2>&1; then
            log_success "Logged in to ${BOLD}${GHCR_REGISTRY}${RESET} as ${BRIGHT_CYAN}${USERNAME}${RESET}"
        else
            log_error "Failed to login to ${GHCR_REGISTRY} as ${USERNAME}"
            exit 1
        fi
    else
        log_warn "GHCR_TOKEN not set in .env — using existing Docker credentials for ${GHCR_REGISTRY}"
    fi
fi

# ---- Tracking Arrays for Result Table ----
SERVICES=()
IMAGES=()
BUILD_STATUSES=()
PUSH_STATUSES=()
SIZES=()
DURATIONS=()

OVERALL_FAILED=0
PIPELINE_START="$(date +%s)"

build_and_push_service() {
    local svc_name="$1"
    local context_dir="$2"
    local image_name="$3"
    shift 3
    local extra_args=("$@")

    local base_image="${GHCR_REGISTRY}/${GHCR_OWNER}/${image_name}"
    local primary_tag="${IMAGE_TAG}"
    local git_sha=""
    if git -C "${context_dir}" rev-parse --short HEAD >/dev/null 2>&1; then
        git_sha="$(git -C "${context_dir}" rev-parse --short HEAD)"
    fi

    # If IMAGE_TAG is 'latest' and git SHA is available, build with <git-sha> and also tag :latest
    if [[ "${primary_tag}" == "latest" && -n "${git_sha}" ]]; then
        primary_tag="${git_sha}"
    fi

    local full_image="${base_image}:${primary_tag}"
    local latest_image="${base_image}:latest"
    local tags_to_push=("${full_image}")
    local display_image="${full_image}"

    if [[ "${TAG_LATEST}" == "true" && "${full_image}" != "${latest_image}" ]]; then
        tags_to_push+=("${latest_image}")
        display_image="${full_image} (+latest)"
    fi

    local start_ts
    start_ts="$(date +%s)"

    local build_status="FAIL"
    local push_status="SKIP"
    local img_size="-"

    log_step "Building ${BRIGHT_MAGENTA}${svc_name}${RESET} ${DIM}(${display_image})${RESET}"

    if [[ ! -f "${context_dir}/Dockerfile" ]]; then
        log_error "Dockerfile not found at ${context_dir}/Dockerfile"
        OVERALL_FAILED=1
    else
        if docker build \
            --platform "${PLATFORM}" \
            -t "${full_image}" \
            "${extra_args[@]}" \
            "${context_dir}"; then
            build_status="PASS"
            img_size="$(get_image_size "${full_image}")"
            log_success "Built ${BOLD}${full_image}${RESET} ${DIM}(${img_size})${RESET}"

            if [[ "${TAG_LATEST}" == "true" && "${full_image}" != "${latest_image}" ]]; then
                if docker tag "${full_image}" "${latest_image}"; then
                    log_success "Tagged ${BOLD}${latest_image}${RESET}"
                else
                    build_status="FAIL"
                    OVERALL_FAILED=1
                    log_error "Failed to tag ${latest_image}"
                fi
            fi

            if [[ "${build_status}" == "PASS" ]]; then
                if [[ "${NO_PUSH}" == "true" ]]; then
                    push_status="SKIP"
                    log_warn "Skipping push for ${svc_name} (--no-push)"
                else
                    log_step "Pushing ${BRIGHT_MAGENTA}${svc_name}${RESET} to ${GHCR_REGISTRY}"
                    local all_pushed=true
                    local tag_ref
                    for tag_ref in "${tags_to_push[@]}"; do
                        if docker push "${tag_ref}"; then
                            log_success "Pushed ${BOLD}${tag_ref}${RESET}"
                        else
                            all_pushed=false
                            OVERALL_FAILED=1
                            log_error "Failed to push ${tag_ref}"
                        fi
                    done
                    if [[ "${all_pushed}" == "true" ]]; then
                        push_status="PASS"
                    else
                        push_status="FAIL"
                    fi
                fi
            fi
        else
            build_status="FAIL"
            push_status="SKIP"
            OVERALL_FAILED=1
            log_error "Failed to build ${full_image}"
        fi
    fi

    local end_ts
    end_ts="$(date +%s)"
    local elapsed=$((end_ts - start_ts))

    SERVICES+=("${svc_name}")
    IMAGES+=("${display_image}")
    BUILD_STATUSES+=("${build_status}")
    PUSH_STATUSES+=("${push_status}")
    SIZES+=("${img_size}")
    DURATIONS+=("$(format_duration "${elapsed}")")
}

# ---- Execute Builds ----
if [[ "${TARGET}" == "all" || "${TARGET}" == "backend" ]]; then
    build_and_push_service \
        "backend" \
        "${ROOT_DIR}/pos-system-backend" \
        "${BACKEND_IMAGE_NAME}"
fi

if [[ "${TARGET}" == "all" || "${TARGET}" == "frontend" ]]; then
    build_and_push_service \
        "frontend" \
        "${ROOT_DIR}/pos-system" \
        "${FRONTEND_IMAGE_NAME}" \
        --build-arg "NEXT_PUBLIC_API_URL=${NEXT_PUBLIC_API_URL:-/api}" \
        --build-arg "NEXT_PUBLIC_USE_MOCK=${NEXT_PUBLIC_USE_MOCK:-false}" \
        --build-arg "NEXT_PUBLIC_SUPABASE_URL=${NEXT_PUBLIC_SUPABASE_URL:-}" \
        --build-arg "NEXT_PUBLIC_SUPABASE_ANON_KEY=${NEXT_PUBLIC_SUPABASE_ANON_KEY:-}"
fi

PIPELINE_END="$(date +%s)"
TOTAL_DURATION="$(format_duration $((PIPELINE_END - PIPELINE_START)))"

# ---- Print Colorful Result Table ----
print_result_table() {
    local col_svc=10
    local col_img=48
    local col_bld=8
    local col_psh=8
    local col_sz=10
    local col_dur=9

    for img in "${IMAGES[@]}"; do
        if (( ${#img} > col_img )); then
            col_img=${#img}
        fi
    done

    local hr_svc hr_img hr_bld hr_psh hr_sz hr_dur
    hr_svc="$(printf '─%.0s' $(seq 1 $((col_svc + 2))))"
    hr_img="$(printf '─%.0s' $(seq 1 $((col_img + 2))))"
    hr_bld="$(printf '─%.0s' $(seq 1 $((col_bld + 2))))"
    hr_psh="$(printf '─%.0s' $(seq 1 $((col_psh + 2))))"
    hr_sz="$(printf '─%.0s' $(seq 1 $((col_sz + 2))))"
    hr_dur="$(printf '─%.0s' $(seq 1 $((col_dur + 2))))"

    echo ""
    echo -e "${BOLD}${BRIGHT_WHITE}📊  GHCR BUILD & PUSH RESULT SUMMARY${RESET}"
    echo -e "${BRIGHT_CYAN}┌${hr_svc}┬${hr_img}┬${hr_bld}┬${hr_psh}┬${hr_sz}┬${hr_dur}┐${RESET}"
    printf "${BRIGHT_CYAN}│${RESET} ${BOLD}${BRIGHT_WHITE}%-${col_svc}s${RESET} ${BRIGHT_CYAN}│${RESET} ${BOLD}${BRIGHT_WHITE}%-${col_img}s${RESET} ${BRIGHT_CYAN}│${RESET} ${BOLD}${BRIGHT_WHITE}%-${col_bld}s${RESET} ${BRIGHT_CYAN}│${RESET} ${BOLD}${BRIGHT_WHITE}%-${col_psh}s${RESET} ${BRIGHT_CYAN}│${RESET} ${BOLD}${BRIGHT_WHITE}%-${col_sz}s${RESET} ${BRIGHT_CYAN}│${RESET} ${BOLD}${BRIGHT_WHITE}%-${col_dur}s${RESET} ${BRIGHT_CYAN}│${RESET}\n" \
        "SERVICE" "GHCR IMAGE" "BUILD" "PUSH" "SIZE" "TIME"
    echo -e "${BRIGHT_CYAN}├${hr_svc}┼${hr_img}┼${hr_bld}┼${hr_psh}┼${hr_sz}┼${hr_dur}┤${RESET}"

    local i
    for ((i = 0; i < ${#SERVICES[@]}; i++)); do
        local b_badge p_badge
        b_badge="$(status_badge "${BUILD_STATUSES[$i]}")"
        p_badge="$(status_badge "${PUSH_STATUSES[$i]}")"
        printf "${BRIGHT_CYAN}│${RESET} ${BOLD}${BRIGHT_MAGENTA}%-${col_svc}s${RESET} ${BRIGHT_CYAN}│${RESET} ${WHITE}%-${col_img}s${RESET} ${BRIGHT_CYAN}│${RESET} %b ${BRIGHT_CYAN}│${RESET} %b ${BRIGHT_CYAN}│${RESET} ${CYAN}%-${col_sz}s${RESET} ${BRIGHT_CYAN}│${RESET} ${YELLOW}%-${col_dur}s${RESET} ${BRIGHT_CYAN}│${RESET}\n" \
            "${SERVICES[$i]}" \
            "${IMAGES[$i]}" \
            "${b_badge}" \
            "${p_badge}" \
            "${SIZES[$i]}" \
            "${DURATIONS[$i]}"
    done

    echo -e "${BRIGHT_CYAN}└${hr_svc}┴${hr_img}┴${hr_bld}┴${hr_psh}┴${hr_sz}┴${hr_dur}┘${RESET}"

    if (( OVERALL_FAILED == 0 )); then
        echo -e "${BOLD}${BRIGHT_GREEN}✔ All tasks completed successfully in ${TOTAL_DURATION}!${RESET}"
        echo -e "${DIM}Deploy with:${RESET} ${BRIGHT_CYAN}cd ${DEVOPS_DIR} && docker compose pull && docker compose up -d${RESET}"
    else
        echo -e "${BOLD}${BRIGHT_RED}✖ Pipeline finished with errors in ${TOTAL_DURATION}.${RESET}"
        echo -e "${BRIGHT_YELLOW}ℹ Tip:${RESET} If you saw ${BOLD}permission_denied: create_package${RESET}:"
        echo -e "  ${DIM}1.${RESET} Ensure your PAT has ${CYAN}write:packages${RESET} (and ${CYAN}read:packages${RESET}) scope."
        echo -e "  ${DIM}2.${RESET} To push to your personal GHCR instead of an org, run: ${BRIGHT_CYAN}$0 --owner ${GHCR_USERNAME:-<your-github-username>}${RESET}"
        echo -e "  ${DIM}3.${RESET} To push to org ${MAGENTA}${GHCR_OWNER}${RESET}, enable package creation in GitHub Org Settings → Packages."
    fi
    echo ""
}

print_result_table

exit "${OVERALL_FAILED}"
