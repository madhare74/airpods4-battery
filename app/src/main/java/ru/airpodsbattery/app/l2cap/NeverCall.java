package ru.airpodsbattery.app.l2cap;

import androidx.annotation.Keep;

/**
 * Вспомогательный класс для расчёта размера artMethod.
 * Методы a() и b() должны идти подряд во внутреннем массиве методов ART.
 * Написан на Java (не Kotlin), чтобы избежать синтетических bridge-методов.
 *
 * Основано на LSPosed/AndroidHiddenApiBypass (Apache 2.0)
 */
@Keep
class NeverCall {
    private static void a() { throw new RuntimeException(); }
    private static void b() { throw new RuntimeException(); }
}
