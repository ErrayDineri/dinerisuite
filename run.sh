#!/usr/bin/env bash
# Launch DineriSuite.
#
# Interface scale follows the desktop, so the suite is the same size as your
# other apps: on KDE Plasma, the scale KWin gives X11 applications (System
# Settings > Display), read here so the app starts at it straight away. Without
# one, the app works it out from the screen. A size chosen in the app's View
# menu is remembered and overrides the desktop's from then on (View > Text
# size > Follow the desktop goes back).
#
# To force a scale for one launch:
#   ./run.sh 2                  (pass the scale as the first argument)
#   DINERISUITE_SCALE=1.5 ./run.sh (or an environment variable)
#
# Set SCALE below if you want a fixed scale on every launch. Leaving it empty
# is recommended: it lets detection and your view menu choice work.
SCALE=""

set -u
DIR="$(cd "$(dirname "$0")" && pwd)"

# Prefer the pinned portable JDK (fetch-jdk.sh) when present, so the app runs
# on the same runtime the release and AppImage use. Falls back to a system JDK
# if jdk/ is absent. Without this, run.sh fails with "java: not found" on a
# machine that has no system Java even though fetch-jdk.sh installed one.
if [ -x "$DIR/jdk/bin/java" ]; then
    export JAVA_HOME="$DIR/jdk"
    export PATH="$DIR/jdk/bin:$PATH"
fi

# Java's X11 toolkit assumes a reparenting window manager. Under the tiling
# and wlroots-family compositors below, Swing windows paint blank white unless
# this hint is set. Set it only when the caller has not set it themselves; it
# is harmless where it is not needed.
if [ -z "${_JAVA_AWT_WM_NONREPARENTING+x}" ]; then
  for d in $(printf '%s' "${XDG_CURRENT_DESKTOP:-}" | tr ':' ' ' | tr '[:upper:]' '[:lower:]'); do
    case "$d" in
      sway|i3|hyprland|river|dwl|bspwm|labwc) export _JAVA_AWT_WM_NONREPARENTING=1; break ;;
    esac
  done
fi

# First numeric argument, or the env var, overrides the default above.
if [[ "${1:-}" =~ ^[0-9]+(\.[0-9]+)?$ ]]; then SCALE="$1"; shift; fi
SCALE="${DINERISUITE_SCALE:-$SCALE}"
SCALE_SOURCE=explicit
# Else the desktop's: KWin's scale for X11 apps (Java runs under XWayland), the
# exact value from System Settings (1.45, not a rounded DPI).
if [[ -z "$SCALE" && "$(uname -s)" == Linux ]]; then
    KS="$(awk -F= '/^\[/{s=$0; next} s=="[Xwayland]" && $1=="Scale"{print $2; exit}' "${XDG_CONFIG_HOME:-$HOME/.config}/kwinrc" 2>/dev/null)"
    if [[ "$KS" =~ ^[0-9]+(\.[0-9]+)?$ ]]; then SCALE="$KS"; SCALE_SOURCE=desktop; fi
fi

ARGS=()
if [[ -n "$SCALE" ]]; then
    # Setting the real HiDPI property here means the first JVM already has the
    # right scale, so the app does not have to relaunch itself to apply it.
    # Where it came from: a scale chosen in the app replaces the desktop's, never an explicit one.
    ARGS+=("-Dsun.java2d.uiScale=$SCALE" "-Ddinerisuite.scaled=$SCALE" "-Ddinerisuite.scaleSource=$SCALE_SOURCE")
fi

# Size the max heap as a share of the machine's RAM rather than a fixed cap, so
# the app scales with the host. 50% leaves room for the scan engine and the
# testing browser, which run as their own processes outside this JVM.
if [ ! -f "$DIR/dist/dinerisuite.jar" ]; then
    echo "dist/dinerisuite.jar not found. Build it first:  ./build.sh" >&2
    exit 1
fi
# Settings > Suite > Performance > Maximum memory usage: a custom limit is left
# in this file as a number of megabytes. Without it, half of system memory.
MEMORY=(-XX:MaxRAMPercentage=50)
# Data kept under the product's former names moves to the present one before this
# script writes anything there (the start-up cache below), or the app's own move,
# which runs only when the new folder is absent, would find it already made.
# The same order as dinerisuite.core.Migration: the newest former name first.
if [ ! -e "$HOME/.dinerisuite" ]; then
    for old in "open""suite" "open""trap"; do
        if [ -d "$HOME/.$old" ]; then mv "$HOME/.$old" "$HOME/.dinerisuite" && break; fi
    done
fi

if [ -r "$HOME/.dinerisuite/memory-mb" ]; then
    MB="$(tr -cd '0-9' < "$HOME/.dinerisuite/memory-mb" | cut -c1-7)"
    if [ -n "$MB" ] && [ "$MB" -ge 256 ]; then MEMORY=("-Xmx${MB}m"); fi
fi
# A startup cache makes the window open sooner. Java writes it as the app is
# closed for the first time after a build, and takes it up on every launch
# after that; a cache that no longer fits is ignored. The pinned JDK only,
# since older ones do not know the option.
CACHE=()
AOT="$HOME/.dinerisuite/cache/startup.aot"
if [ -x "$DIR/jdk/bin/java" ] && grep -q '^JAVA_VERSION="25' "$DIR/jdk/release" 2>/dev/null; then
    if [ -s "$AOT" ] && [ "$AOT" -nt "$DIR/dist/dinerisuite.jar" ] && [ "$AOT" -nt "$DIR/jdk/release" ]; then
        CACHE=("-XX:AOTCache=$AOT" -Xlog:aot=off -Xlog:cds=off)
    elif mkdir -p "${AOT%/*}" 2>/dev/null; then
        CACHE=("-XX:AOTCacheOutput=$AOT" -Xlog:aot=off -Xlog:cds=off)
    fi
fi
exec java "${MEMORY[@]}" "${CACHE[@]}" -XX:+UseG1GC -XX:G1PeriodicGCInterval=300000 "${ARGS[@]}" -jar "$DIR/dist/dinerisuite.jar" "$@"
