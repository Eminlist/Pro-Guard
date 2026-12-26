# Pro Guard™ 0.4.0
Şəffaf, ailə təhlükəsizliyi üçün Android valideyn/uşaq cihaz əlaqə tətbiqi.

## Android tətbiqləri
- Admin (`com.proguard.admin`): valideyn paneli — xəritə, zonalar, statistika, əmrlər.
- Child (`com.proguard.child`): uşaq cihazı — məkan xidməti, SOS, statistika.
- Hər iki tətbiq eyni stabil imza açarını istifadə edir; gələcək yeniləmələr mövcud tətbiqin üstünə quraşdırıla bilər. Hər yeniləmədə `versionCode`-u artırın.

## 0.4.0-da həyata keçirilib
- Firebase Authentication (e-poçt/şifrə və Google girişi).
- Admin 10 dəqiqəlik, birdəfəlik 8 simvolluq qoşulma kodu yaradır; Child kodu daxil edərək öz hesabını valideyn hesabına bağlayır.
- Admin paneli qoşulmuş cihazları Cloud Firestore-dan canlı izləyir.
- Child razılığı ilə görünən foreground xidmət bildirişi altında GPS məkanı, batareya, şarj vəziyyəti və internet növü göndərilir.
- Admin-də OSM əsaslı canlı xəritə: cihaz işarəsi, dəqiqlik dairəsi, istiqamət, zonalar.
- Təhlükəsiz zonalar (Ev/Bağça): Admin xəritədə uzun basaraq zona yaradır; Child giriş/çıxış xəbərdarlıqlarını `alerts` kolleksiyasına yazır.
- Bugünkü ekran vaxtı: Child `UsageStatsManager` ilə statistikanı göndərir (istifadə icazəsi tələb olunur).
- Əmrlər: Admin `commands` alt-kolleksiyasına `locate`, `ring`, `block`, `unblock` yazır; Child icra edir. Bloklama yalnız Device Owner / Profile Owner rejimində realdır (Android məhdudiyyəti).
- SOS düyməsi (Child), cihaz yenidən başladıqda xidmət bərpası, Device Admin ilə silinmədən qoruma.
- Premium tünd/göy Compose teması və xüsusi launcher ikonu hər iki tətbiqdə.

## Tələb olunan Firebase qurulumu
1. Firebase Console-da istifadə olunan Authentication provayderlərini aktiv edin (Email/Password və Google).
2. Cloud Firestore-u aktiv edin.
3. Firestore **Rules** bölməsində bu repo-dakı `firestore.rules` məzmununu yayımlayın. Açıq read/write qaydalarından istifadə etməyin.
4. Hər iki Android application ID-ni eyni Firebase layihəsində qeyd edin və iki GitHub Actions Firebase JSON secret-ini konfiqurasiya edin.

Qoşulma axını `firestore.rules` Firebase layihəsinə yayımlanana qədər işləməyəcək.

## GitHub Actions secret-ləri
Firebase:
- `ADMIN_GOOGLE_SERVICES_JSON_B64`
- `CHILD_GOOGLE_SERVICES_JSON_B64`

İmzalama (eyni keystore daimi saxlanmalıdır):
- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Əlavə:
- `MAPS_API_KEY`

Heç vaxt `google-services.json`, JKS keystore və ya şifrələri repo-ya commit etməyin.

## Build
```bash
gradle --no-daemon :admin:assembleDebug :child:assembleDebug
```
GitHub-da `main`-ə push avtomatik debug APK artifact-lərini yığır; **Actions → ProGuard™ Release → Run workflow** stabil imzalı `ProGuard-Admin.apk` və `ProGuard-Child.apk`-nı GitHub Release kimi yayımlayır.

## Hələ implement edilməyib
- Media yükləmə (seçilmiş media razılığı yalnız bayraqdır; real upload yoxdur).
- FCM push bildirişləri (hazırda xəbərdarlıqlar Firestore `alerts` kolleksiyasındadır).
- Audio/video funksiyaları yoxdur; kamera/mikrofon heç vaxt gizli işlədilmir.

## Məxfilik və təhlükəsizlik
Qoşulma açıq və görünəndir. Child tərəfindəki paylaşım nəzarəti görünür və istənilən vaxt söndürülə bilər. Gizli tətbiq rejimi, gizli qeyd və ya səssiz media toplama yoxdur.
