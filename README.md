# Mint Tea — Phase 0

تجربة واحدة: معرفة ما يعمل فعلًا على أندرويد الحقيقي. نسختان من نفس الكود، `play` و`full`.

| | `play` | `full` |
|---|---|---|
| UsageStats | نعم | نعم |
| Overlay | نعم | نعم |
| إمكانية الوصول | **لا تُعلن** | نعم |
| الكشف | فحص UsageStats كل ثانية | حدث النافذة |

`applicationId = com.anterago.minttea`، `versionCode = 1`، مفتاح واحد للنسختين.

## المرحلة الأولى (الوضع الحالي)

التطبيق الآن تطبيق مهام وعادات وتقويم وصندوق أفكار محلي بالكامل، مع تذكيرات وقاعدة بيانات Room.
تفاصيل ما نُفّذ ونتائج الاختبارات: [docs/phase-1-report.md](docs/phase-1-report.md).

```bash
./gradlew :app:testFullDebugUnitTest          # 38 اختبارًا آليًا
./gradlew :app:assemblePlayRelease :app:assembleFullRelease
```

## المتطلبات

- JDK 17
- Android SDK: `platforms;android-36`، `build-tools;36.0.0`، `platform-tools`
- `local.properties` فيه `sdk.dir=/path/to/Android/Sdk`

## البناء

```bash
./gradlew :app:assemblePlayDebug :app:assembleFullDebug
./gradlew :app:assemblePlayRelease :app:assembleFullRelease
```

المخرجات:

```
app/build/outputs/apk/play/release/app-play-release.apk
app/build/outputs/apk/full/release/app-full-release.apk
```

## التوقيع

`keystore/minttea-release.jks` موجود ومُنشأ، وكلماته في `keystore/keystore.properties`.
المجلد `keystore/` مستثنى من git: **انسخ الملفين إلى مكانين آمنين الآن**. لا تغيّر المفتاح أبدًا.

بدلًا من الملف، يمكن تمرير المتغيرات:

```bash
export MINTTEA_STORE_PASSWORD='...'
export MINTTEA_KEY_PASSWORD='...'
export MINTTEA_KEY_ALIAS=minttea
```

## التثبيت والفحص السريع

```bash
adb install -r app/build/outputs/apk/full/release/app-full-release.apk
adb shell settings get secure enabled_accessibility_services
adb logcat -c && adb logcat | grep -E "BlockingEngine|MintTea"
```

`BlockingEngine` يسجّل مصدر الكشف والزمن بالملي ثانية لكل حظر. هذا قياس التجربتين 4 و6.

## قبل القياس

الدليل الكامل خطوة بخطوة للتجارب العشر: [docs/manual-experiments.md](docs/manual-experiments.md).

1. امنح صلاحية الاستخدام من شاشة «الحالة».
2. امنح Overlay.
3. (نسخة `full` فقط) مكّن خدمة إمكانية الوصول.
4. اضغط «تصدير التقرير» على كل جهاز واحفظ الناتج.

املأ `docs/phase-zero-results.md` من التقارير. التجربة 9 تحتاج بناءً بـ`versionCode = 0` أولًا ثم التثبيت فوقه بـ`1`.

## إصدار GitHub وربطه بـObtainium

1. ارفع `versionCode` (و`versionName`) في `app/build.gradle.kts`. النسختان تستخدمان القيمة نفسها، ويجب أن يكون `versionCode` الجديد أكبر من السابق حتى يُقبل التحديث.
2. ابنِ النسختين الموقعتين:

```bash
./gradlew :app:assemblePlayRelease :app:assembleFullRelease
```

3. تحقق من التوقيع قبل الرفع:

```bash
apksigner verify --print-certs app/build/outputs/apk/full/release/app-full-release.apk
```

4. أنشئ وسمًا (tag) ورابط GitHub للإصدار، وارفع الـ APK فقط. لا ترفع `keystore/` أبدًا. اسم الوسم يطابق `versionName` مثل `v0.1.0`:

```bash
TAG=v0.1.0
git tag "$TAG"
git push origin "$TAG"
gh release create "$TAG" \
  app/build/outputs/apk/play/release/app-play-release.apk \
  app/build/outputs/apk/full/release/app-full-release.apk \
  --title "Mint Tea $TAG" --notes "إصدار المرحلة صفر"
```

بدل `gh` يمكن إنشاء الإصدار من صفحة GitHub ← Releases ← «Draft a new release»، واختيار الوسم ورفع الملفين.

5. في Obtainium: أضف رابط المستودع (`https://github.com/<owner>/<repo>`). الإصدار يحتوي ملفين، فحدّد لكل إدخال مرشحًا واحدًا عبر «Filter APKs by regular expression»: 
   - نسخة `full`: `app-full-release\.apk$`
   - نسخة `play`: `app-play-release\.apk$`

   أضف إدخالين منفصلين إن أردت النسختين. Obtainium يقرأ اسم الوسم كإصدار، ويقبل التحديث عندما يزيد `versionCode` ويبقى المفتاح نفسه.

## ملاحظات تنفيذ

- `TimerExpiryWorker` موضوع داخل `service/AlarmScheduler.kt` (لا حزمة `work/`).
- `BOOT_COMPLETED` فقط، لا `LOCKED_BOOT_COMPLETED`: DataStore لا يعمل قبل فك القفل.
- لا `USE_EXACT_ALARM`، ولا `QUERY_ALL_PACKAGES`، ولا `isAccessibilityTool="true"`.
