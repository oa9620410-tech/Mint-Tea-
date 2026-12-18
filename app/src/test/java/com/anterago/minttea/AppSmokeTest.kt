package com.anterago.minttea

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** فحص تدخين لواجهات التطبيق: فتح التبويبات ومحرر المهام وشاشات المرحلة صفر دون انهيار. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class AppSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun tabsAndEditorsOpenWithoutCrash() {
        compose.onNodeWithTag("tab_0").assertExists()
        compose.onNodeWithText("+ مهمة جديدة").assertExists()

        // فتح محرر مهمة جديدة وإغلاقه
        compose.onNodeWithText("+ مهمة جديدة").performClick()
        compose.onNodeWithText("مهمة جديدة").assertExists()
        compose.onNodeWithText("عنوان المهمة").assertExists()
        compose.onNodeWithText("إلغاء").performClick()

        // المهام
        compose.onNodeWithTag("tab_1").performClick()
        compose.onNodeWithText("+ مهمة").assertExists()

        // التقويم
        compose.onNodeWithTag("tab_2").performClick()
        compose.onNodeWithText("يومي، أسبوعي، وشهري").assertExists()
        compose.onNodeWithText("أسبوع").performClick()
        compose.onNodeWithText("يوم").performClick()

        // العادات
        compose.onNodeWithTag("tab_3").performClick()
        compose.onNodeWithText("العادات والروتين").assertExists()
        compose.onNodeWithText("الروتين اليومي").performClick()
        compose.onNodeWithText("طبّق روتين اليوم", substring = true).assertExists()

        // المزيد ثم صندوق الأفكار
        compose.onNodeWithTag("tab_4").performClick()
        compose.onNodeWithText("صندوق الأفكار").performClick()
        compose.onNodeWithText("فكرة جديدة…").assertExists()
        compose.onNodeWithText("‹ رجوع").performClick()

        // شاشة الحالة (المرحلة صفر)
        compose.onNodeWithText("الحالة والفحوصات").performScrollTo().performClick()
        compose.onNodeWithText("فحوصات المرحلة صفر").assertExists()
        compose.onNodeWithText("‹ رجوع").performClick()

        // شاشة التركيز
        compose.onNodeWithText("التركيز والمؤقت").performScrollTo().performClick()
        compose.onNodeWithText("المؤقت").assertExists()
    }

    @Test fun createTaskThroughEditorAppearsInList() {
        compose.onNodeWithText("+ مهمة جديدة").performClick()
        compose.onNodeWithText("عنوان المهمة").performTextInput("مراجعة المشروع")
        compose.onNodeWithText("30 د").performScrollTo().performClick()
        compose.onNodeWithText("وقت النهاية", substring = true).assertExists()
        compose.onNodeWithText("حفظ").performScrollTo().performClick()
        // انتظر انتهاء الحفظ غير المتزامن في قاعدة البيانات وإغلاق المحرر
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("عنوان المهمة").fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()

        // المهمة أُضيفت بتاريخ اليوم ووقت 09:00 ومدة 30 دقيقة
        compose.onNodeWithText("مراجعة المشروع").assertExists()
        compose.onNodeWithText("09:00 – 09:30").assertExists()

        compose.onNodeWithTag("tab_1").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("مراجعة المشروع").assertExists()
        compose.onNodeWithText("مجدولة").assertExists()

        // بعد إعادة إنشاء النشاط تبقى المهمة معروضة من قاعدة البيانات
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("tab_1").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("مراجعة المشروع").assertExists()
    }
}
