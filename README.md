# ProGuard

Şəffaf ailə təhlükəsizliyi: Admin + Child Android tətbiqləri (Firebase).

## Əsas imkanlar
- Canlı GPS, zonalar, batareya, internet, SOS
- Avtomatik / əl ilə səs yazısı (1 saatlıq fayllar, telefonda qalır)
- Uzaqdan şəkil və 10 saniyəlik video
- **Canlı səs** və **canlı görüntü** (yaxın real-time)
- Media siyahısı + seçilmiş faylı Drive-a yükləmə
- Telegram push, PIN, Device Admin, ikon gizlətmə
- Cədvəl və xəbərdarlıqlar seçimli

## Firebase
1. Firestore Rules: `firestore.rules` məzmununu yayımlayın
2. Storage Rules: `storage.rules` məzmununu yayımlayın (Canlı üçün Storage aktiv olmalıdır)
3. Authentication: Email/Password + Google
4. `google-services.json` hər modul üçün

## Yeniləmə
Tətbiq açılarkən GitHub Release-dən yeni versiya yoxlanılır.

Build: GitHub Actions → **Build and Release** (versiya: `version.properties`)
