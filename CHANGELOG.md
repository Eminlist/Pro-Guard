## 0.9.36
- Telegram tokeni artıq APK-nın içində saxlanılmır (açıq repoda sızma riski aradan qalxır). Bu versiyaya keçməzdən ƏVVƏL uşaq tətbiqində "Telegram ayarlarını yadda saxla və test et" düyməsinə bir dəfə bas ki, token telefonda qalsın.
- Valideyn giriş kodu daha güclü qorunur: duz (salt) + 5 səhv cəhddən sonra artan gözləmə vaxtı. Mövcud kodun dəyişmir.
- Telegram tokeni artıq valideyn tərəfindən admin paneldən bir dəfə yazılır və uşağın telefonuna avtomatik gedir (hər dəfə əl ilə yazmaq lazım deyil). Admin → cihaz → "Telegram xəbərdarlıq".

## 0.9.35
- Canlı səs düzəlişi: cədvəl/daim səs yazısı açıq olanda mikrofonu tutduğu üçün canlı baxışda səs gəlmirdi (yalnız şəkil). İndi canlı səs açılanda fon yazısı müvəqqəti dayanır, canlı bitəndə özü bərpa olunur — canlı video+səs yenə işləyir.

## 0.9.34
- Səsə proqramın içində "Qulaq as" — artıq Drive brauzerdə açılmır. Səs Firebase Storage üzərindən birbaşa proqramda oynadılır (oynat/dayandır). Drive "giriş lazım" problemi aradan qalxır.

## 0.9.33
- Konum "ağıllı interval": uşaq tərpənəndə iz qalır, dayananda GPS/data az gedir (batareya + mobil data qənaəti). "Məkanı yenilə" yenə dərhal dəqiq ölçü verir.
- Səs yazısı rejimi əlavə olundu (Ayarlar): Əl ilə / Cədvəl (iş saatı) / Daim. Əvvəl cədvəl heç aktivləşmirdi — düzəldildi.
- Müddətli bloklama: "Blokla" sətrinin yanındakı ⏱ düyməsi ilə 30 dəq / 1 / 2 / 4 saat və ya müddətsiz seç. Müddət bitəndə tətbiq özü açılır.
- "Fayllar" ekranı yeni temaya uyğunlaşdırıldı.

## 0.9.32
- "Marşrut" bölməsi silindi (işləmirdi).
- "Admin-i gizlət" funksiyası tam silindi — bu, ikon gizlədəndən sonra proqrama girilməməsi problemini də aradan qaldırır.
- Çıxış artıq əsas ekrandan da əlçatandır: yuxarı soldakı dəyirmi nişana bas → "Çıxış" (başqa hesabla girmək üçün).
- Tətbiq siyahısı: uşaq telefonundakı daha çox tətbiq görünür və paket adı yerinə əsl ad (məs. "Chrome") göstərilir.

## 0.9.31
- Yeni ad və loqo: uşaq tətbiqi "Guard™", valideyn tətbiqi "ProGuard™"; yeni qalxan ikonu (mavi + yaşıl √).
- Valideyn tətbiqinə müasir, təmkinli görünüş: teal-navy başlıq/menyu, təmiz ağ məlumat kartları, yalnız cüzi qızılı aksent. Köhnə zeytun-sarı "robotik" görünüş dəyişdirildi.
- Daxili başlıqlar yeni adlara uyğunlaşdırıldı; icazə siyahılarında tətbiq "Guard™" kimi görünür.
- Silinmə qoruması (device-admin) onsuz da mövcuddur — quraşdırmada aktivləşdirilir.

<!--ru-->
- Новое имя и логотип: детское приложение «Guard™», родительское «ProGuard™»; новая иконка-щит.
- Современный, сдержанный вид родительского приложения: тёмно-бирюзовые панели, чистые белые карточки, лишь лёгкий золотой акцент.
- Внутренние заголовки приведены к новым именам.

<!--tr-->
- Yeni ad ve logo: çocuk uygulaması "Guard™", ebeveyn "ProGuard™"; yeni kalkan simgesi.
- Ebeveyn uygulamasına modern, sade görünüm: teal-lacivert çubuklar, temiz beyaz kartlar, yalnızca hafif altın vurgu.

<!--en-->
- New name and logo: child app "Guard™", parent app "ProGuard™"; new shield icon.
- Modern, restrained look for the parent app: teal-navy bars, clean white cards, only a subtle gold accent.
- In-app titles aligned to the new names.

## 0.9.30
- Xəritə artıq boş/ağ qalmır: kafel mənbəyi açar tələb edən Carto-dan açarsız OpenStreetMap-ə keçirildi. Köhnə boş kafel keşi də sıfırlanır.
- Admin geri düyməsi: ana ekranda birbaşa çıxmaq əvəzinə "çıxmaq istəyirsən?" təsdiqi gəlir; alt səhifələrdə geri dashboard-a qayıdır.

<!--ru-->
- Карта больше не остаётся пустой: источник тайлов переключён с Carto (требует ключ) на OpenStreetMap (без ключа); старый кэш пустых тайлов сбрасывается.
- Кнопка «Назад» в админке: на главном экране теперь спрашивает подтверждение выхода, на внутренних — возвращает на дашборд.

<!--tr-->
- Harita artık boş kalmıyor: tile kaynağı anahtar isteyen Carto'dan anahtarsız OpenStreetMap'e geçirildi; eski boş tile önbelleği sıfırlanıyor.
- Yönetici geri tuşu: ana ekranda çıkış onayı sorar, iç sayfalarda panoya döner.

<!--en-->
- Map no longer stays blank: tile source switched from Carto (needs an API key) to key-free OpenStreetMap; the old blank-tile cache is reset.
- Admin back button: on the home screen it now asks to confirm exit; on inner pages it returns to the dashboard.

## 0.9.29
- Admin "Əmrlər" menyusu bölmələrə ayrıldı: Canlı, Səs yazısı, Şəkil/Video, Telefon, Nəzarət — daha səliqəli, əsl proqram kimi.
- Data qənaəti: yazılar Drive-a artıq yalnız Wi-Fi-da yüklənir, mobil internet yeyilmir. İstəsən Admin-dən söndürə bilərsən.
- Aylıq mobil data sayğacı və limit əlavə olundu. Admin "Məlumat" səhifəsində görünür; "Data qənaəti" ayarlarından Wi-Fi-only və limit dəyişilir.
- Mobil data aylıq limitin 90%-nə çatanda xəbərdarlıq gəlir.
- Drive-da 14 gündən köhnə fayllar özü silinir (15 GB bol çatsın); gün Admin ayarından dəyişilir.
- Xəritə düzəldildi: yaxınlaşdıranda qaralmır və donmur — kafel gələnə qədər üst zoom-dakı görüntü dərhal göstərilir, kafellər daha ağıllı saxlanılır (az yaddaş).
<!--ru-->
- Меню «Команды» в админке разбито на разделы — аккуратнее.
- Экономия трафика: записи загружаются в Drive только по Wi-Fi; добавлен месячный счётчик и лимит мобильного трафика с предупреждением на 90%.
- Файлы в Drive старше 14 дней удаляются автоматически.
- Карта: при увеличении больше не чернеет и не зависает.
<!--tr-->
- Yönetici «Komutlar» menüsü bölümlere ayrıldı.
- Veri tasarrufu: kayıtlar Drive'a yalnızca Wi-Fi'de yüklenir; aylık mobil veri sayacı ve limiti eklendi (%90'da uyarı).
- Drive'da 14 günden eski dosyalar otomatik silinir.
- Harita: yakınlaştırınca artık kararmıyor/donmuyor.
<!--en-->
- Admin "Commands" menu split into clear sections.
- Data saving: recordings upload to Drive on Wi-Fi only; added a monthly mobile-data counter and cap with a 90% warning.
- Drive files older than 14 days are deleted automatically.
- Map: zooming no longer goes black or freezes (parent-tile fallback + smarter LRU tile cache).
## 0.9.28
- Uşaq telefonunda mikrofon/kamera icazəsi verilməyəndə xidmət çökürdü; düzəldildi. Məkan və əmrlər artıq dayanmır.
- İşıqlı rejimdə giriş/PIN və ayar sahələrindəki yazı görünmürdü; düzəldildi.
- Əmrlər daha sabit gəlir, lazımsız fasiləsiz sorğu azaldıldı (batareya və Firebase xərci).
<!--ru-->
- Служба падала без разрешения микрофона/камеры — исправлено, геолокация и команды больше не прерываются.
- В светлой теме текст в полях ввода был не виден — исправлено.
- Команды приходят стабильнее, лишние запросы сокращены.
<!--tr-->
- Mikrofon/kamera izni yokken servis çöküyordu — düzeltildi, konum ve komutlar artık kesilmiyor.
- Açık temada giriş/PIN alanlarındaki metin görünmüyordu — düzeltildi.
- Komutlar daha kararlı geliyor, gereksiz sorgular azaltıldı.
<!--en-->
- Service crashed when mic/camera permission was missing — fixed; location and commands no longer stop.
- Input text was invisible in light theme — fixed.
- Commands arrive more reliably; wasteful polling reduced.
## 0.9.27
- İkonu gizlədəndə Samsung üçün addım çıxır: basılı saxla və Sil.
- Admin-də telefonun geri düyməsi proqramı bağlamır.
- Xəritənin sağında + və − var. Xəritə yaddaşa yazılır və tez açılır.
<!--ru-->
- Назад не закрывает программу. На карте есть увеличение.
<!--tr-->
- Geri tuşu uygulamayı kapatmaz. Haritada büyütme var.
<!--en-->
- Back no longer closes Admin. The map has zoom buttons and caches tiles.
