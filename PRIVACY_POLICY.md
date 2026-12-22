# Gizlilik Politikası / Privacy Policy

**Uygulama / App:** Aile Sağlık (Family Health)  
**Paket Adı / Package ID:** `io.github.pringless01.ailesaglik`  
**Geliştirici / Developer:** Musa Su  
**Lisans / License:** MIT License (`https://github.com/pringless01/aile-saglik/blob/main/LICENSE`)  
**Son Güncelleme / Last Updated:** 2026-12-22  
**İletişim / Contact:** `https://github.com/pringless01/aile-saglik/issues`

---

## Türkçe (TR)

### 1. Özet
**Aile Sağlık**, açık kaynaklı, kar amacı gütmeyen ve **sunucusuz** bir sağlık takip uygulamasıdır. Uygulamanın geliştiricisi hiçbir kişisel verinizi, sağlık ölçümünüzü, fotoğrafınızı veya cihaz kimliğinizi toplamaz, saklamaz, satmaz veya üçüncü taraflarla paylaşmaz.

- **Hesap / Kayıt Yok:** E-posta, telefon numarası veya şifre gerekmez.
- **Sunucu Yok:** Geliştiriciye ait hiçbir merkezi sunucu, veritabanı veya bulut hizmeti yoktur.
- **Reklam ve Analitik Yok:** Reklam SDK'sı, analitik aracı veya çökme izleme servisi kullanılmaz.

### 2. İşlenen Veriler ve Depolama
- **Kamera ve Fotoğraflar (Cihaz İçi OCR):** Ölçüm cihazı ekranını (tansiyon / kan şekeri) okumak için kamera veya seçilen galeri görseli kullanılır. Görüntü işleme ve metin tanıma (Google ML Kit ve cihaz içi 7-segment algoritmaları) **yalnızca cihazınızın RAM belleğinde** yapılır. Görüntüler diske kaydedilmez, hiçbir sunucuya yüklenmez ve işlem biter bitmez bellekten temizlenir.
- **Ölçüm Kayıtları:** Kullanıcı tarafından onaylanan tansiyon (büyük/küçük/nabız) ve kan şekeri (`mg/dL`, `mmol/L`) kayıtları, cihaz içi **Room** veritabanında saklanır. Uygulama `backup_rules.xml` ve `data_extraction_rules.xml` yapılandırmaları ile veritabanını ve tercih dosyalarını Google bulut yedeklemesinin dışında tutar.
- **Kriptografik Anahtarlar:** İsteğe bağlı aile eşleştirme sırasında oluşturulan Nostr özel anahtarı ve aile AES-256-GCM şifreleme anahtarı, cihazınızın **Android Keystore** donanım/yazılım destekli anahtar deposu ile korunarak yerel DataStore'da saklanır.

### 3. İsteğe Bağlı Aile Eşleştirme (Uçtan Uca Şifreli Senkronizasyon)
- Bir aile çemberine QR kod ile katıldığınızda veya çember oluşturduğunuzda, ölçümleriniz **AES-256-GCM** ile cihazınızda şifrelenir ve yalnızca güvenli **`wss://`** bağlantıları üzerinden herkese açık Nostr röleleri aracılığıyla eşleştirilmiş aile cihazlarına iletilir.
- Röle sunucuları ölçüm değerlerinizi, notlarınızı veya isimlerinizi göremez; yalnızca rastgele görünümlü şifreli veri paketlerini ve anonim bir genel anahtarı (npub/hex) taşır.
- Aile çemberine katılmadığınız sürece hiçbir veri cihazınızdan çıkmaz.

### 4. Verilerin Silinmesi
İstediğiniz zaman uygulama içinden **Bilgi (i) → Tüm Verileri Sil** seçeneğiyle cihazınızdaki tüm ölçümleri, aile çemberi anahtarlarını, kullanıcı tercihlerini ve arka plan senkronizasyon görevlerini tek dokunuşla kalıcı olarak silebilirsiniz. Uygulamayı kaldırmak da tüm yerel verileri siler. (Not: Daha önce şifreli olarak paylaşılan röle kopyaları üçüncü taraf halka açık Nostr rölelerinin saklama politikalarına tabidir ve anahtarınız silindikten sonra deşifre edilemez.)

### 5. İzinlerin Kullanım Amacı
- **Kamera (`CAMERA`):** Ölçüm cihazı ekranındaki sayıları okumak ve aile eşleştirme QR kodunu taramak için.
- **İnternet (`INTERNET`):** Yalnızca isteğe bağlı aile çemberi senkronizasyonu için (`wss://`).
- **Bildirimler (`POST_NOTIFICATIONS`):** Eşleştirilen aile bireylerinden yeni ölçüm geldiğinde uyarı göstermek için.
- **Ön Plan Servisi (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`):** Aktif bir aile çemberiniz varsa anlık ölçüm bildirimlerini kaçırmamak için şifreli röle dinleyicisini sürdürmek amacıyla.
- **Açılışta Başlatma (`RECEIVE_BOOT_COMPLETED`):** Telefon yeniden başladıktan sonra, açtığınız günlük ölçüm hatırlatmalarını yeniden kurmak için. Hiçbir veri gönderilmez.

### 6. Tıbbi Uyarı (Medical Disclaimer)
Aile Sağlık **tıbbi bir cihaz değildir** ve doğrudan telefon sensörleriyle tansiyon veya kan şekeri ölçümü yapmaz. Uygulama yalnızca sertifikalı harici ölçüm cihazlarının ekranındaki değerleri kaydetmeye ve aile bireyleriyle paylaşmaya yardımcı olur. Optik okuma (OCR) ışık, yansıma veya açı nedeniyle hata yapabilir; kaydedilen değerleri her zaman cihaz ekranıyla doğrulayınız. Tanı, tedavi veya acil kararlar için mutlaka bir sağlık profesyoneline danışınız.

### 7. Çocukların Gizliliği
Uygulama 13 yaşın altındaki çocuklara yönelik değildir ve bilerek çocuklardan kişisel veri toplamaz.

### 8. Şeffaflık ve İletişim
Kaynak kodun tamamı MIT Lisansı altında herkese açık olarak incelenebilir:  
`https://github.com/pringless01/aile-saglik`  
Sorular veya gizlilik bildirimleri için GitHub Issues sayfasını kullanabilirsiniz.

---

## English (EN)

### 1. Summary
**Aile Sağlık (Family Health)** is an open-source, non-profit, **serverless** family health log app. The developer does not collect, store, sell, or share any personal data, health measurements, photos, or device identifiers.

- **No Accounts:** No email, phone number, or password is required.
- **No Servers:** There is no developer-operated backend server, database, or cloud service.
- **No Ads or Analytics:** No advertising SDKs, analytics trackers, or crash-reporting services are included.

### 2. Data Processed and Storage
- **Camera & Photos (On-Device OCR):** The camera or a user-selected gallery image is used to read blood pressure or blood glucose monitor LCD screens. Image processing and OCR (Google ML Kit and on-device 7-segment algorithms) run **solely in your device's RAM**. Photos are not written to disk, never uploaded to any server, and are released immediately after processing.
- **Measurement Logs:** Confirmed blood pressure (systolic/diastolic/pulse) and blood glucose (`mg/dL`, `mmol/L`) entries are stored locally in an on-device **Room** database. `backup_rules.xml` and `data_extraction_rules.xml` exclude the database and preferences from Android cloud backups.
- **Cryptographic Keys:** Optional family-sync keys (Nostr private key and family AES-256-GCM symmetric key) are protected by **Android Keystore** and stored locally in DataStore.

### 3. Optional Family Sync (End-to-End Encrypted)
- When you create or join a family circle via QR code, measurements are encrypted on your device using **AES-256-GCM** and relayed exclusively over TLS **`wss://`** connections via public Nostr relays to paired family devices.
- Relays cannot read your measurements, notes, or names; they only forward opaque ciphertext associated with an anonymous public key.
- If you do not join a family circle, no data ever leaves your device.

### 4. Data Deletion
You can permanently delete all local measurements, family circle keys, preferences, and background sync jobs at any time from **Info (i) → Delete All Data**. Uninstalling the app also removes all local data. (Previously published encrypted payloads on public third-party Nostr relays follow each relay's retention policy and cannot be decrypted once the circle key is deleted.)

### 5. Permissions
- **Camera (`CAMERA`):** Reading monitor LCD displays and scanning family pairing QR codes.
- **Internet (`INTERNET`):** Optional encrypted family sync over `wss://` only.
- **Notifications (`POST_NOTIFICATIONS`):** Alerting paired family members when a new reading arrives.
- **Foreground Service (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`):** Keeping the encrypted relay listener alive while a family circle is active so real-time measurement alerts are delivered reliably.
- **Start at Boot (`RECEIVE_BOOT_COMPLETED`):** Re-arming the daily measurement reminders you enabled after the phone restarts. No data is sent.

### 6. Medical Disclaimer
Aile Sağlık is **not a medical device** and does not measure blood pressure or blood glucose using phone sensors. It only logs and shares readings shown on external certified monitors. OCR can misread digits due to glare, angle, or lighting; always confirm values against your monitor screen. Consult a qualified healthcare professional for diagnosis, treatment, or medical emergencies.

### 7. Children's Privacy
This app is not directed to children under 13 and does not knowingly collect personal information from children.

### 8. Transparency & Contact
The complete source code is open for audit under the MIT License:  
`https://github.com/pringless01/aile-saglik`  
For privacy questions or bug reports, please open an issue on GitHub.
