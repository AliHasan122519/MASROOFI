# مصروفي | MASROOFI

تطبيق أندرويد عربي (RTL، ريال سعودي) لإدارة المصاريف والحسابات والبطاقات مع التقاط تلقائي لإشعارات البنوك وتحقق متعدد المراحل.
المبالغ تُخزَّن كأعداد صحيحة بالهللات (Long) دون أي فاصلة عائمة.

## البناء والتشغيل
1. المتطلبات: JDK 17، Android SDK (platform 35، build-tools 35.0.0).
2. `echo "sdk.dir=/path/to/android-sdk" > local.properties`
3. نسخة تجريبية: `./gradlew :app:assembleDebug` ← `app/build/outputs/apk/debug/app-debug.apk`
4. نسخة إصدار موقّعة:
   - أنشئ مفتاحك: `keytool -genkeypair -v -keystore release.jks -alias masroofi -keyalg RSA -keysize 3072 -validity 9125`
   - أنشئ `keystore.properties` في الجذر: `storeFile=release.jks` و`storePassword=…` و`keyAlias=masroofi` و`keyPassword=…`
   - `./gradlew :app:assembleRelease` ← `app/build/outputs/apk/release/app-release.apk`
   - (الملفان `*.jks` و`keystore.properties` مُتجاهَلان في git — لا ترفعهما أبداً.)
5. التثبيت: `adb install -r app-release.apk` أو انقل الملف للهاتف وفعّل «التثبيت من مصادر غير معروفة».
6. بعد أول تشغيل: امنح «الوصول إلى الإشعارات» من إعدادات النظام ليلتقط التطبيق إشعارات البنوك.

## الاختبار
- `./gradlew :app:testDebugUnitTest` (85 اختباراً: المحلل، دفتر الأستاذ، التصدير، النسخ الاحتياطي، واجهات Robolectric)
- `./gradlew :app:lintDebug`

## خيارات اختيارية (local.properties)
`supabase.url` و`supabase.anonKey` — هيكل المزامنة فقط، غير مفعّل افتراضياً.

## حدود صريحة (اقرأها)
- قوالب البنوك في `assets/bank_templates` **للتعرّف فقط** وليست مُتحقَّقاً منها على رسائل بنوك حقيقية؛ أي إشعار غير مطابق يذهب لـ«تحتاج مراجعة» ولا يُعتمد تلقائياً. حدّث القوالب بعد مقارنتها برسائل حقيقية.
- لم يُجرَّب التطبيق على جهاز أو محاكي فعلي (البيئة بلا emulator): الاختبارات تعمل عبر Robolectric فقط. لم يُختبر فعلياً: الاستماع للإشعارات، مشاركة الملفات، نافذة البصمة، إخراج PdfDocument.
- ربط البنوك (Open Banking) غير مفعّل: لا يوجد API حقيقي مُفعَّل، ولا يدّعي التطبيق ذلك. المزامنة السحابية وDrive وTelegram وOCR والمساعد الخارجي = هيكل غير مفعّل.
- المساعد الذكي يجيب من بياناتك المحلية فقط (بدون نموذج لغوي خارجي).
- ترخيص خط Dubai Bold غير مُتحقَّق منه للتوزيع العام؛ Tajawal بترخيص OFL (`docs/Tajawal-OFL-LICENSE.txt`).
- النصوص العربية مضمّنة في الكود (لا ملفات resources) — لا دعم إنجليزي حالياً.
- مفتاح التوقيع المحلي تم توليده في بيئة مؤقتة ولا يصلح للنشر؛ أنشئ مفتاحك الخاص.
- لم تُجرَّب نسخة R8 (الإصدار) تشغيلياً؛ فُحصت بنيوياً فقط (الفئات المطلوبة موجودة).
