#!/bin/bash
# usage: run.sh [--serial <id>] [--bare|--preview] [--apk <bugged.apk>] [--build] [--repeat <n>] [case...]
set -u
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../.." && pwd)
modes="bare preview"
apk=""
build=0
repeat=1
picked=""
while [ $# -gt 0 ]; do
    case $1 in
        --serial) export ANDROID_SERIAL=$2; shift ;;
        --bare) modes=bare ;;
        --preview) modes=preview ;;
        --apk) apk=$2; shift ;;
        --build) build=1 ;;
        --repeat) repeat=$2; shift ;;
        -h|--help) sed -n 2p "$0"; exit 0 ;;
        *) picked="$picked $1" ;;
    esac
    shift
done

BUGGED=vadiole.bugged.debug
SERVICE=$BUGGED/vadiole.bugged.ClipboardService
PROBE=local.clipprobe
DRIVER=$PROBE/.Driver
GBOARD=com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME
SWIFTKEY=com.touchtype.swiftkey/com.touchtype.KeyboardService
HELIBOARD=helium314.keyboard/.latin.LatinIME
CASES="silent button toast_copied toast_link toast_copying toast_copyright clean_link plain_text sentence rapid share
gboard_open gboard_after gboard_open_long gboard_after_long swiftkey_open swiftkey_after plain_after gboard_open_twice tap_after_long first_preview"

serial=${ANDROID_SERIAL:-$(adb get-serialno 2>/dev/null)}
export ANDROID_SERIAL=$serial
logs=/tmp/bugged-clipboard-tests/$serial-$(date +%Y%m%d-%H%M%S)
mkdir -p "$logs"
passed=0 failed=0 skipped=0 failures=""

dsh() { adb shell "$@" | tr -d '\r'; }

install_if_changed() {
    local file=$1 package=$2 mark=/data/local/tmp/clipboard-tests-$2.sha sum
    sum=$(shasum "$file" | cut -c1-40)
    [ "$(dsh cat "$mark" 2>/dev/null)" = "$sum" ] && dsh pm path "$package" | grep -q package: && return 1
    adb install -r -t "$file" >/dev/null || { echo "install failed: $file"; exit 2; }
    dsh "echo $sum > $mark"
    return 0
}

prepare() {
    [ -n "$serial" ] || { echo "no device"; exit 2; }
    local sdk changed=0
    sdk=$(dsh getprop ro.build.version.sdk)
    [ "$sdk" -ge 33 ] || echo "warning: API $sdk has no clipboard preview; expectations assume API 33+"
    local load cores
    load=$(uptime | sed 's/.*averages*: *\([0-9]*\).*/\1/')
    cores=$(sysctl -n hw.ncpu 2>/dev/null || nproc)
    [ "$load" -lt "$cores" ] || echo "warning: host load $load on $cores cores; late events make timing cases fail"
    if [ ! -f "$here/build/probe.apk" ] || [ -n "$(find "$here/probe" -newer "$here/build/probe.apk" -type f)" ]; then
        "$here/build.sh" >/dev/null || exit 2
    fi
    saved_bare=$(dsh settings get global bugged_bare)
    saved_ime=$(dsh settings get secure default_input_method)
    saved_services=$(dsh settings get secure enabled_accessibility_services)
    install_if_changed "$here/build/probe.apk" $PROBE && changed=1
    if [ $build = 1 ]; then
        (cd "$repo" && ./gradlew assembleDebug 2>&1 | tee /tmp/gradle-clipboard-tests.log | tail -5)
    fi
    [ -n "$apk" ] || apk=$(ls -t "$repo"/app/build/outputs/apk/debug/*.apk 2>/dev/null | head -1)
    if [ -n "$apk" ]; then
        install_if_changed "$apk" $BUGGED && changed=1
    fi
    dsh pm path $BUGGED | grep -q package: || { echo "$BUGGED is not installed; pass --apk or --build"; exit 2; }
    if [ $changed = 1 ] || ! dsh dumpsys accessibility | grep "Bound services" | grep -q "Clipboard Probe Driver"; then
        dsh settings put secure enabled_accessibility_services "''"
        sleep 1
    fi
    dsh settings put secure accessibility_enabled 1
    dsh settings put secure enabled_accessibility_services $DRIVER
    wait_bound 1
    dsh settings put secure stylus_handwriting_enabled 0
    saved_notify=$(dsh settings get secure clipboard_show_access_notifications)
    dsh settings put secure clipboard_show_access_notifications 0
    dsh settings put system screen_off_timeout 1800000
    dsh svc power stayon true
    dsh input keyevent KEYCODE_WAKEUP
    dsh wm dismiss-keyguard
    echo "device $serial, API $sdk, $(dsh getprop ro.product.model), Bugged $(dsh dumpsys package $BUGGED | grep -m1 versionName | tr -d ' '), logs in $logs"
}

wait_bound() {
    local i bound
    for i in $(seq 1 30); do
        bound=$(dsh dumpsys accessibility | sed -n '/Bound services/,/Enabled services/p' | tr -d '\n')
        [ "$(echo "$bound" | grep -o "Service\[" | wc -l | tr -d ' ')" -ge "$1" ] && echo "$bound" | grep -q "Clipboard Probe Driver" && return 0
        sleep 0.5
    done
    echo "accessibility services did not bind: $bound"
    return 1
}

driver() { adb shell am broadcast -n "$PROBE/.Driver\\\$Command" "$@" | tr -d '\r' | sed -n 's/.*data="\(.*\)"/\1/p'; }

dismiss_preview() {
    local i
    for i in $(seq 1 15); do
        driver --es action dismiss | grep -q "overlay=false" && return 0
        sleep 1
    done
    echo "  preview overlay still on screen"
}

reset() {
    local mode=$1 seed=${2:-1}
    dsh input keyevent KEYCODE_HOME
    dismiss_preview
    driver --es action clear >/dev/null
    dsh settings put secure enabled_accessibility_services $DRIVER
    dsh pm clear $BUGGED >/dev/null
    if [ "$mode" = bare ]; then
        dsh settings put global bugged_bare 1
    else
        dsh settings delete global bugged_bare >/dev/null
        [ "$seed" = 1 ] && echo '<map><boolean name="welcomed" value="true" /><boolean name="previews" value="true" /></map>' |
            adb shell "run-as $BUGGED sh -c 'mkdir -p shared_prefs && cat > shared_prefs/setup.xml'"
    fi
    local attempt
    for attempt in 1 2 3; do
        dsh settings put secure enabled_accessibility_services "$DRIVER:$SERVICE"
        wait_bound 2 && break
        [ $attempt = 3 ] && return 1
    done
    dsh ime set $ime >/dev/null 2>&1
    sleep 1.5
    adb logcat -c
}

b64() { printf '%s' "$1" | base64 | tr -d '\n'; }

link() {
    local length=${1:-0} nonce path pad
    nonce=$(date +%s)$RANDOM
    path="item/$nonce"
    if [ "$length" -gt 0 ]; then
        pad=$((length - ${#path} - 52))
        path="$path/$(printf 'a%.0s' $(seq 1 $pad))"
    fi
    dirty="https://shop.example.org/$path?fbclid=IwAR$nonce&id=7"
    clean="https://shop.example.org/$path?id=7"
}

probe() {
    local token=t$RANDOM$RANDOM i done=""
    [ "$mode" = bare ] && set -- --ez suppress true "$@"
    local args="" arg
    for arg in "$@"; do args="$args '${arg//\'/\'\\\'\'}'"; done
    dsh "am start -n $PROBE/.Probe -f 0x10008000 --es token $token $args" >/dev/null
    for i in $(seq 1 60); do
        [ -n "$after_start" ] && { $after_start; after_start=""; }
        done=$(adb logcat -d -s ClipProbe | grep "DONE token=$token" | tail -1)
        [ -n "$done" ] && break
        sleep 0.5
    done
    [ -n "$done" ] && sleep 1.5
    adb logcat -d -v time -s ClipProbe Bugged ClipDriver > "$logs/$mode-$name-$round.log"
    if [ -z "$done" ]; then
        got="<no report>"; ime_shown=-; reads=-; writes=-
        return
    fi
    got=$(adb shell run-as $PROBE cat files/$token)
    ime_shown=$(echo "$done" | sed -n 's/.*ime=\([a-z]*\).*/\1/p')
    reads=$(grep -c "read cleaned=" "$logs/$mode-$name-$round.log")
    writes=$(( $(grep -c "read cleaned=true" "$logs/$mode-$name-$round.log") + $(grep "label=Clean link" "$logs/$mode-$name-$round.log" | grep -o "at=[0-9]*" | sort -u | wc -l) ))
}

expect() {
    local want=$1 problems="" rule
    shift
    [ "$got" = "$want" ] || problems="$problems clip: want '$(short "$want")' got '$(short "$got")';"
    for rule in "$@"; do
        case $rule in
            reads=*) [ "$reads" = "${rule#*=}" ] || problems="$problems reads: want ${rule#*=} got $reads;" ;;
            reads\<=*) [ "$reads" != - ] && [ "$reads" -le "${rule#*<=}" ] || problems="$problems reads: want <=${rule#*<=} got $reads;" ;;
            writes\<=*) [ "$writes" != - ] && [ "$writes" -le "${rule#*<=}" ] || problems="$problems writes: want <=${rule#*<=} got $writes;" ;;
            ime) [ "$ime_shown" = true ] || problems="$problems keyboard hidden;" ;;
        esac
    done
    local detail="reads=$reads writes=$writes ime=$ime_shown"
    if [ -z "$problems" ]; then
        passed=$((passed + 1))
        printf 'PASS  %-7s %-18s %s\n' "$mode" "$name" "$detail"
    else
        failed=$((failed + 1))
        failures="$failures $mode/$name"
        printf 'FAIL  %-7s %-18s %s |%s\n' "$mode" "$name" "$detail" "$problems"
    fi
}

skip() {
    skipped=$((skipped + 1))
    printf 'SKIP  %-7s %-18s %s\n' "$mode" "$name" "$1"
}

short() {
    local text=$1
    [ ${#text} -gt 90 ] && text="${text:0:60}...${text: -25} (${#text} chars)"
    echo "$text"
}

in_bare() { [ "$mode" = bare ]; }

c_silent() {
    link; probe --es how silent --es data "$(b64 "$dirty")"
    if in_bare; then expect "$dirty" reads=0 writes\<=0; else expect "$clean" reads=0 writes\<=1; fi
}

c_button() {
    link; probe --es how click --es data "$(b64 "$dirty")"
    if in_bare; then expect "$clean" reads=1 writes\<=1; else expect "$clean" reads=0 writes\<=1; fi
}

toast_case() {
    link; probe --es how silent --es toast "$1" --es data "$(b64 "$dirty")" --ei wait 4000
    if in_bare && [ "$2" = match ]; then expect "$clean" reads=1 writes\<=1
    elif in_bare; then expect "$dirty" reads=0 writes\<=0
    else expect "$clean" reads=0 writes\<=1; fi
}
c_toast_copied() { toast_case "Copied to clipboard" match; }
c_toast_link() { toast_case "Link copied" match; }
c_toast_copying() { toast_case "Copying files…" none; }
c_toast_copyright() { toast_case "Copyright notice" none; }

c_clean_link() {
    local text="https://shop.example.org/item/$(date +%s)$RANDOM?id=7"
    if in_bare; then probe --es how click --es data "$(b64 "$text")"; else probe --es how silent --es data "$(b64 "$text")"; fi
    if in_bare; then expect "$text" reads\<=1 writes\<=0; else expect "$text" reads=0 writes\<=0; fi
}

c_plain_text() {
    local text="Meeting moved to 5pm, room $RANDOM"
    if in_bare; then probe --es how click --es data "$(b64 "$text")"; else probe --es how silent --es data "$(b64 "$text")"; fi
    if in_bare; then expect "$text" reads\<=1 writes\<=0; else expect "$text" reads=0 writes\<=0; fi
}

c_sentence() {
    link
    local how=silent
    in_bare && how=click
    probe --es how $how --es data "$(b64 "Look at this $dirty it is great")"
    expect "Look at this $clean it is great" reads=1 writes\<=1
}

c_rapid() {
    link; local first=$dirty
    link; local second=$dirty clean2=$clean
    local how=silent
    in_bare && how=click
    local gap=400
    in_bare || gap=1500
    probe --es how $how --ei repeat $gap --es data "$(b64 "$first")" --es data2 "$(b64 "$second")" --ei wait 3500
    if in_bare; then expect "$clean2" reads\<=2 writes\<=2; else expect "$clean2" reads\<=1 writes\<=2; fi
}

click_sheet_copy() {
    local i result
    for i in $(seq 1 12); do
        sleep 0.5
        result=$(driver --es action click --es id ":id/copy,:id/chooser_copy_button")
        case $result in clicked=true*) echo "$result" >> "$logs/$mode-$name-$round.driver"; return ;; esac
    done
    echo "copy button not found: $result" >> "$logs/$mode-$name-$round.driver"
}

c_share() {
    link
    after_start=click_sheet_copy
    probe --es how share --es data "$(b64 "$dirty")"
    expect "$clean" reads\<=1
}

keyboard_case() {
    local board=$1 when=$2 length=$3
    if ! dsh ime list -a -s | grep -q "^${board%%/*}/"; then skip "${board%%/*} not installed"; return; fi
    link "$length"
    probe --es how silent --es keyboard "$when" --ei open "${OPEN:-1000}" --es data "$(b64 "$dirty")" --ei wait 4000
    if in_bare && [ "$length" -gt 0 ]; then expect "$clean" ime reads=1 writes\<=1
    elif in_bare; then expect "$clean" ime reads=1 writes\<=1
    elif [ "$length" -gt 0 ]; then expect "$clean" ime reads=1 writes\<=1
    elif [ "$when" = after ]; then expect "$clean" ime reads=0 writes\<=1
    else expect "$clean" ime reads\<=1 writes\<=1; fi
}
c_gboard_open() { keyboard_case $GBOARD before 0; }
c_gboard_after() { keyboard_case $GBOARD after 0; }
c_gboard_open_long() { keyboard_case $GBOARD before 750; }
c_gboard_after_long() { keyboard_case $GBOARD after 750; }
c_swiftkey_open() { keyboard_case $SWIFTKEY before 0; }
c_swiftkey_after() { keyboard_case $SWIFTKEY after 0; }
c_gboard_open_twice() {
    link; local first=$dirty
    link; local second=$dirty clean2=$clean
    probe --es how silent --es keyboard before --ei repeat 3000 --es data "$(b64 "$first")" --es data2 "$(b64 "$second")" --ei wait 4000
    if in_bare; then expect "$clean2" ime reads=2 writes\<=2; else expect "$clean2" ime reads\<=2 writes\<=3; fi
}
tap_field() { sleep "${OPEN:-2}"; dsh input tap 540 490; }
c_tap_after_long() {
    link "${LEN:-750}"
    after_start=tap_field
    probe --es how silent --es data "$(b64 "$dirty")" --ei wait 6000
    expect "$clean" ime reads\<=1 writes\<=1
}
c_plain_after() {
    if ! dsh ime list -a -s | grep -q "^${HELIBOARD%%/*}/"; then skip "${HELIBOARD%%/*} not installed"; return; fi
    link
    probe --es how silent --es keyboard after --es data "$(b64 "$dirty")" --ei wait 4000
    if in_bare; then expect "$clean" ime reads=1 writes\<=1; else expect "$clean" ime reads=0 writes\<=1; fi
}

c_first_preview() {
    link; probe --es how silent --es toast "Copied to clipboard" --es data "$(b64 "$dirty")"
    expect "$clean" reads=0 writes\<=1
}

modes_of() {
    case $1 in
        first_preview) echo preview ;;
        *) echo bare preview ;;
    esac
}

ime_of() {
    case $1 in
        swiftkey_*) echo $SWIFTKEY ;;
        plain_*) echo $HELIBOARD ;;
        *) echo $GBOARD ;;
    esac
}

prepare
selected=${picked:-$CASES}
for name in $selected; do
    type "c_$name" >/dev/null 2>&1 || { echo "unknown case: $name (known: $(echo $CASES))"; exit 2; }
done
for mode in $modes; do
    for name in $selected; do
        case " $(modes_of $name) " in *" $mode "*) ;; *) continue ;; esac
        for round in $(seq 1 $repeat); do
            ime=$(ime_of $name)
            after_start=""
            seed=1
            [ $name = first_preview ] && seed=0
            if ! reset $mode $seed; then skip "reset failed"; continue; fi
            "c_$name"
        done
    done
done
[ "$saved_ime" = null ] || dsh ime set "$saved_ime" >/dev/null 2>&1
if [ "$saved_notify" = null ]; then dsh settings delete secure clipboard_show_access_notifications >/dev/null; else dsh settings put secure clipboard_show_access_notifications "$saved_notify"; fi
if [ "$saved_bare" = null ]; then dsh settings delete global bugged_bare >/dev/null; else dsh settings put global bugged_bare "$saved_bare"; fi
[ "$saved_services" = null ] && saved_services=$SERVICE
dsh settings put secure enabled_accessibility_services "$saved_services"
echo "$passed passed, $failed failed, $skipped skipped on $serial (logs: $logs)"
[ $failed = 0 ] || { echo "failed:$failures"; exit 1; }
