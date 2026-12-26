# ProGuard 0.5.0 (sadə Java versiyası)

Şəffaf ailə təhlükəsizliyi: valideyn (Admin) və uşaq (Child) Android tətbiqləri, Firebase üzərində.

## Admin
- E-poçt/şifrə və Google girişi
- 10 dəqiqəlik birdəfəlik 8 simvolluq qoşulma kodu
- Qoşulmuş Child cihazları: canlı xəritə (OSM), məkan, dəqiqlik, batareya, şarj, internet növü, son əlaqə
- Təhlükəsiz zonalar: xəritədə uzun basaraq yarat, giriş/çıxış xəbərdarlıqları
- Bugünkü ekran vaxtı statistikası və tətbiq bloklama əmrləri
- Məkanı yenilə / cihazı zənglə tap əmrləri

## Child
- E-poçt/şifrə və Google girişi, kodu daxil edib valideynə qoşulma
- Görünən foreground bildirişi ilə GPS xidməti (məkan, batareya, statistika)
- SOS düyməsi, istifadə statistikası icazəsi, Device Admin qorunması
- Cihaz yenidən başladıqda xidmət bərpası

## Vacib
1. Firebase Console → Firestore → Rules bölməsində `firestore.rules` məzmununu yayımlayın.
2. Child-da məkan icazəsini, fon məkanını, bildirişləri və istifadə statistikasını açın.
3. Tətbiq bloklama yalnız Device Owner / Profile Owner rejimində realdır (Android məhdudiyyəti).

Build: `gradle --no-daemon :admin:assembleRelease :child:assembleRelease`
GitHub: Actions → Build and Release → Run workflow (repo secretləri ilə stabil imzalı APK-lar Release-ə çıxır).
