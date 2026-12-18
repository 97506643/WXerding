#!/usr/bin/env python3
"""Source contracts + real SDK37 Kotlin compile + bounded screenshot-ratio math.

No Gradle, Android runtime, emulator, phone or rendered screenshot test. Geometry uses
1178px/360dp as an estimate for the supplied same-device images. Text glyph/baseline,
font substitution, font scale, IME and actual insets still require device validation.
"""
from pathlib import Path
import argparse
import math
import re
import subprocess
import tempfile
import zipfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--cache', type=Path, required=True,
                        help='Existing Gradle modules-2/files-2.1 artifact cache')
    parser.add_argument('--android-jar', type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    ui = root / 'app/src/main/java/com/luckycry/blackearstud/ui'
    home_path = ui / 'SettingsHome.kt'
    icon_path = ui / 'SettingsIcons.kt'
    home = home_path.read_text()
    icons = icon_path.read_text()
    checks = 0

    def check(condition, description):
        nonlocal checks
        if not condition:
            raise AssertionError(description)
        checks += 1

    check('data class Entry(val title: String, val subtitle: String, val id: String)' in home,
          'Caller supplies real route metadata, not copied Hchat categories/counts')
    for member in ('Activity', 'LinearLayout', 'TextWatcher', 'EditText', 'RippleDrawable'):
        check(member in home, 'Native API: ' + member)
    for forbidden in ('androidx.', 'import com.luckycry.blackearstud.R', 'Typeface.BOLD',
                      'setTypeface(typeface, 1)', 'fontScale', 'fitsSystemWindows',
                      'getSharedPreferences', 'setOnApplyWindowInsetsListener'):
        check(forbidden not in home + icons, 'No forbidden dependency/side effect: ' + forbidden)
    check(not re.search(r'(?<![A-Za-z])R\.', home + icons), 'No host/module resource IDs')
    check('Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)' in home,
          'Use system font without synthetic bold')
    check(home.count('includeFontPadding = false') >= 2, 'Text labels and input omit font padding')
    check('background = null' in home and 'backgroundTintList = null' in home,
          'Transparent input has no system underline')
    check('setSingleLine(true)' in home and 'hint = "搜索功能和插件"' in home,
          'Single line search with target hint, no claim of plugin inventory')
    check('SettingsIcon.Kind.SEARCH' in home and 'SettingsIcon.Kind.CHEVRON' in home,
          'Search and disclosure are separate vector Views')
    check('onEntry(entry.id)' in home and 'onTab(index)' in home and 'onQuery(value)' in home,
          'All user actions dispatch real callbacks')
    check('features.filter {' in home and 'it.title.contains(needle, ignoreCase = true)' in home,
          'Search only caller-provided real features')
    check('val entries = if (needle.isEmpty()) categories else' in home,
          'Blank search restores exact caller categories')
    check('没有匹配的功能' in home and '暂无可用功能' in home, 'Explicit empty states')
    check('if (selectedTab != 0) return' in home,
          'Caller supplies real content for entertainment/plugins/settings tabs')
    check('card.addView(row, LinearLayout.LayoutParams(-1, -2))' in home,
          'Rows wrap content, retaining room at larger system font scales')
    check('minimumHeight = dp(Styles.ROW_MIN_HEIGHT_DP)' in home, 'Rows have 64dp minimum')
    check('root.addView(card, LinearLayout.LayoutParams(-1, -2))' in home,
          'Card wraps four rows and never fills fake categories/viewport')
    check('navigation.elevation = 0f' in home and 'navigation.translationZ = 0f' in home,
          'No thick floating-bar shadow')
    check('LinearLayout(activity)' in home and 'NAV_ICON_DP' in home and 'NAV_LABEL_SP' in home,
          'Navigation uses separate icon and label children')
    for glyph in ('▦', '▶', '✚', '⚙', '⌕', '›', '‹'):
        check(glyph not in home + icons, 'No font/Unicode icon: ' + glyph)
    for kind in ('GRID', 'PLAY', 'PUZZLE', 'SETTINGS', 'SEARCH', 'CHEVRON', 'BACK'):
        check('Kind.' + kind in icons, 'Canvas implements icon ' + kind)
    for contract in ('override fun onDraw(canvas: Canvas)', 'min(width, height) / 24f',
                     'canvas.translate(', 'canvas.scale(scale, scale)', 'Paint.ANTI_ALIAS_FLAG',
                     'Path.FillType.EVEN_ODD', 'path.cubicTo(', 'canvas.drawRoundRect(',
                     'canvas.drawCircle(12f, 12f, 10f, paint)', 'paint.color = Color.WHITE'):
        check(contract in icons, 'Real vector drawing: ' + contract)
    # Parse declared public Styles rather than duplicating a second set of component metrics.
    numbers = {key: int(value) for key, value in re.findall(r'const val (\w+) = (\d+)\b', home)}
    expected = {
        'ROOT_HORIZONTAL_DP': 12, 'TITLE_TOP_DP': 48, 'TITLE_BOTTOM_DP': 22,
        'TITLE_SP': 30, 'SEARCH_HEIGHT_DP': 50, 'SEARCH_RADIUS_DP': 25,
        'SEARCH_HINT_SP': 18, 'HEADING_SP': 16, 'CARD_RADIUS_DP': 24,
        'CARD_INNER_HORIZONTAL_DP': 16, 'ROW_MIN_HEIGHT_DP': 64,
        'ROW_TITLE_SP': 20, 'ROW_SUBTITLE_SP': 14, 'NAV_HEIGHT_DP': 64,
        'NAV_MARGIN_HORIZONTAL_DP': 24, 'NAV_MARGIN_BOTTOM_DP': 12,
        'NAV_RADIUS_DP': 32, 'NAV_ICON_DP': 28, 'NAV_LABEL_SP': 13,
    }
    for key, expected_value in expected.items():
        check(numbers.get(key) == expected_value, 'Public style contract: ' + key)
    for color in ('#F7F7F7', '#FFFFFF', '#8C91A7'):
        check(color in home, 'Neutral target palette: ' + color)
    print(f'PASS {checks} home/icon source and metric contracts', flush=True)

    density_estimate = 1178 / 360
    comparisons = [
        ('search left', numbers['ROOT_HORIZONTAL_DP'], 39, 46),
        ('title/card text left', numbers['ROOT_HORIZONTAL_DP'] + numbers['CARD_INNER_HORIZONTAL_DP'], 91, 109),
        ('search height', numbers['SEARCH_HEIGHT_DP'], 158, 180),
        ('row pitch', numbers['ROW_MIN_HEIGHT_DP'], 210, 280),
        ('navigation left', numbers['NAV_MARGIN_HORIZONTAL_DP'], 80, 91),
        ('navigation width', 360 - numbers['NAV_MARGIN_HORIZONTAL_DP'] * 2, 1020, 996),
        ('navigation height', numbers['NAV_HEIGHT_DP'], 210, 230),
    ]
    for name, dp, target, old in comparisons:
        predicted = dp * density_estimate
        check(math.isfinite(predicted), name + ' finite geometry')
        check(abs(predicted - target) / target < .055, name + ' within bounded target ratio')
        check(abs(predicted - target) < abs(old - target), name + ' closer than supplied old image')
        print(f'  estimated {name}: {predicted:.1f}px; target {target}px; old {old}px', flush=True)
    natural_card = (6 * numbers['ROW_MIN_HEIGHT_DP'] + 2 * numbers['CARD_VERTICAL_DP'])
    check(natural_card == 392, 'Six real categories produce 392dp natural card, not viewport fill')
    check(numbers['TITLE_SP'] < 36 and numbers['ROW_TITLE_SP'] < 22,
          'Remove oversized old title/category text')
    check(numbers['TITLE_TOP_DP'] < 70, 'Reduce title top gap; caller also removes duplicate inset')
    print('PASS bounded geometry estimates (not Android screenshot/render assertions)', flush=True)

    check(args.android_jar.is_file(), 'Android SDK jar exists')
    with zipfile.ZipFile(args.android_jar) as sdk:
        for api in ('android/app/Activity.class', 'android/view/View.class',
                    'android/graphics/Canvas.class', 'android/graphics/Path.class'):
            check(api in sdk.namelist(), 'Compile against actual SDK API: ' + api)

    def jar(group, name, version):
        matches = list((args.cache / group / name / version).glob('*/' + name + '-' + version + '.jar'))
        if len(matches) != 1:
            raise RuntimeError(f'Expected exactly one existing cached {name}:{version}: {matches}')
        return str(matches[0])

    compiler = jar('org.jetbrains.kotlin', 'kotlin-compiler-embeddable', '2.4.20')
    stdlib = jar('org.jetbrains.kotlin', 'kotlin-stdlib', '2.4.20')
    coroutines = jar('org.jetbrains.kotlinx', 'kotlinx-coroutines-core-jvm', '1.10.2')
    annotations = jar('org.jetbrains', 'annotations', '13.0')
    reflect = jar('org.jetbrains.kotlin', 'kotlin-reflect', '1.6.10')
    compiler_classpath = ':'.join([compiler, stdlib, coroutines, annotations, reflect])
    with tempfile.TemporaryDirectory(prefix='blackearstud-home-style-') as temp:
        work = Path(temp)
        contract = work / 'HomeContract.kt'
        contract.write_text('''package com.luckycry.blackearstud.ui
import android.app.Activity
import android.widget.LinearLayout
// Compiled (not run): ensures the exact integration API is real and type-correct.
private fun integration(a: Activity, r: LinearLayout, n: LinearLayout) {
    SettingsHome.build(activity=a, root=r, navigation=n, query="", selectedTab=0, night=false,
        categories=listOf(SettingsHome.Entry("聊天", "3 项功能", "CHAT")),
        features=listOf(SettingsHome.Entry("消息防撤回", "点击进入设置", "ANTI_RECALL")),
        onQuery={ _: String -> }, onEntry={ _: String -> }, onTab={ _: Int -> })
    SettingsHome.build(activity=a, root=r, navigation=n, query="", selectedTab=3, night=true,
        categories=emptyList(), features=emptyList(),
        onQuery={}, onEntry={}, onTab={}, accentOverride=0xffB69BEF.toInt(), selectedOverride=0xff3C344F.toInt())
}
fun main() {
    val entry = SettingsHome.Entry("聊天", "3 项功能", "CHAT")
    check(entry.title == "聊天" && entry.subtitle == "3 项功能" && entry.id == "CHAT")
    check(SettingsHome.Styles.ROOT_HORIZONTAL_DP == 12)
    check(SettingsHome.Styles.TITLE_SP == 30)
    check(SettingsHome.Styles.ROW_MIN_HEIGHT_DP == 64)
    check(SettingsHome.Styles.NAV_HEIGHT_DP == 64)
    check(SettingsHome.Styles.LIGHT_BACKGROUND == "#F7F7F7")
    println("PASS real compiled Entry/Styles JVM contracts (no Android View construction)")
}
''')
        classes = work / 'classes'
        classes.mkdir()
        compile_classpath = ':'.join([str(args.android_jar), stdlib, annotations])
        subprocess.run([
            'java', '-cp', compiler_classpath, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
            '-no-stdlib', '-no-reflect', '-jvm-target', '21',
            '-classpath', compile_classpath, '-d', str(classes),
            str(home_path), str(icon_path), str(contract)
        ], check=True)
        subprocess.run(['java', '-cp', ':'.join([str(classes), compile_classpath]),
                        'com.luckycry.blackearstud.ui.HomeContractKt'], check=True)
    print(f'PASS actual Kotlin compile against {args.android_jar}; no Gradle/device invoked')
    print(f'PASS {checks} total source/metric/geometry/SDK checks')


if __name__ == '__main__':
    main()
