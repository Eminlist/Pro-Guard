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
