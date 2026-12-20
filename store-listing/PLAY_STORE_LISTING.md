# Google Play Console Yayın Rehberi & Mağaza Metinleri

Bu dosya, **Aile Sağlık (`io.github.pringless01.ailesaglik`)** uygulamasını Google Play Console'a yüklerken kullanılacak tüm mağaza metinlerini ve politika beyanı yanıtlarını içerir.

- **Paket Adı (applicationId):** `io.github.pringless01.ailesaglik`
- **Sürüm:** `0.24.0` (`versionCode = 7`)
- **Gizlilik Politikası URL'si:** `https://github.com/pringless01/aile-saglik/blob/main/PRIVACY_POLICY.md`
- **Kaynak Kod / Destek URL'si:** `https://github.com/pringless01/aile-saglik`
- **İkon (512×512 PNG, RGB):** [icon-512.png](icon-512.png)
- **Özellik Grafiği (1024×500 PNG, RGB):** [feature-graphic-1024x500.png](feature-graphic-1024x500.png)

---

## 1. Mağaza Girişi — Türkçe (`tr-TR`)

- **Uygulama Adı (en fazla 30 karakter):** `Aile Sağlık` *(11 karakter)*
- **Kısa Açıklama (en fazla 80 karakter):**  
  `Fotoğrafla tansiyon ve şeker takibi. Sunucusuz, şifreli, açık kaynak.` *(69 karakter)*
- **Tam Açıklama (en fazla 4000 karakter):**
```text
Aile Sağlık, büyüklerimizin günlük tansiyon ve kan şekeri ölçümlerini kağıda yazma veya akılda tutma zahmetini ortadan kaldırmak için geliştirilmiş, açık kaynaklı ve sunucusuz bir aile takip uygulamasıdır.

ÖNE ÇIKAN ÖZELLİKLER
• Kamerayla Otomatik Okuma (Cihaz İçi OCR): Tansiyon veya kan şekeri ölçüm cihazınızın LCD ekranının fotoğrafını çekin; büyük/küçük tansiyon, nabız veya şeker değeri (mg/dL, mmol/L) saniyeler içinde algılansın.
• Çoklu Kontrol ve Güvenlik Uyarıları: Cihaz içi 7-segment ve ML Kit birleşik okuma motoru, alternatif okuma önerileri ve tıbbi aralık/absürt değer doğrulamalarıyla hatalı kayıt riskini azaltır.
• Kolay Mod (Büyük Yazı & Yüksek Kontrast): Yaşlı bireyler için sade, erişilebilir ve yüksek kontrastlı arayüz.
• Sunucusuz ve Uçtan Uca Şifreli Aile Paylaşımı: Hesap, e-posta veya aylık sunucu ücreti yok! QR kod ile eşleşen aile bireyleri, ölçümleri AES-256-GCM ile şifrelenmiş olarak halka açık Nostr röleleri (wss://) üzerinden anlık paylaşır.
• Anlık Bildirimler: Aile bireyleriniz yeni bir ölçüm kaydettiğinde (veya yüksek/kritik değerde) anında bildirim alın.
• Tam Gizlilik ve Tek Dokunuşla Silme: Fotoğraflar diske kaydedilmez ve hiçbir sunucuya yüklenmez. Yerel veriler cihazınızda tutulur; istediğiniz an "Bilgi → Tüm Verileri Sil" ile tüm kayıtları kalıcı olarak silebilirsiniz.
• Açık Kaynak (MIT Lisansı): Reklamsız, analitiksiz, topluluk denetimine açık kod tabanı.

TIBBİ UYARI
Aile Sağlık tıbbi bir cihaz değildir ve telefon sensörleriyle doğrudan tansiyon veya kan şekeri ölçmez. Yalnızca harici sertifikalı ölçüm cihazlarının ekranındaki değerleri kaydetmeye ve paylaşmaya yardımcı olur. Optik okuma (OCR) hata yapabilir; kaydetmeden önce değerleri cihaz ekranıyla doğrulayınız. Tanı ve tedavi için mutlaka hekiminize danışınız.
```

---

## 2. Store Listing — English (`en-US`)

- **App Name (max 30 chars):** `Family Health - Aile Sağlık` *(27 chars)*
- **Short Description (max 80 chars):**  
  `Photo blood pressure & glucose log. Serverless, encrypted, open-source.` *(71 chars)*
- **Full Description (max 4000 chars):**
```text
Family Health (Aile Sağlık) is an open-source, serverless Android app built to help families and older adults log daily blood pressure and blood glucose readings without handwriting or memorizing numbers.

KEY FEATURES
• On-Device Photo OCR: Snap a photo of your blood pressure or glucose monitor LCD screen to extract SYS/DIA/PUL or glucose (mg/dL, mmol/L) directly on your phone.
• Multi-Pass Decision Engine: Combines on-device 7-segment recognition and ML Kit with alternative reading chips and plausibility warnings to reduce misreads.
• Easy Mode: Large text, generous touch targets, and high-contrast cards tailored for older adults.
• Serverless End-to-End Encrypted Family Sync: No accounts, no email, no subscription servers. Pair family members by QR code and sync readings encrypted with AES-256-GCM over public Nostr relays (wss://).
• Instant Notifications: Receive alerts when a paired family member records a new or critical measurement.
• Privacy First & One-Tap Deletion: Photos are processed strictly in RAM and never saved or uploaded. All local data can be permanently wiped anytime via "Info → Delete All Data".
• Open Source (MIT License): Ad-free, analytics-free, transparent code.

MEDICAL DISCLAIMER
Family Health is not a medical device and does not measure blood pressure or blood glucose using phone sensors. It only helps record and share values displayed on external certified monitors. Always verify OCR results against your monitor screen and consult a healthcare professional for medical decisions.
```

---

## 3. Uygulama İçeriği / Policy Declarations (Play Console)

### A. Gizlilik Politikası (Privacy Policy)
- URL: `https://github.com/pringless01/aile-saglik/blob/main/PRIVACY_POLICY.md`

### B. Veri Güvenliği (Data Safety)
- **Uygulama kullanıcı verisi topluyor veya paylaşıyor mu?**
  - **Hayır (No)** — Geliştiricinin işlettiği hiçbir sunucuya veri gönderilmez, üçüncü taraflara satış veya analitik paylaşımı yoktur.
  - *Not (şeffaflık):* Play Console inceleme notunda, isteğe bağlı aile eşleştirme sırasında kullanıcıların kendi cihazlarında oluşturulan AES-256-GCM şifreli verilerin yalnızca TLS (`wss://`) üzerinden herkese açık Nostr rölelerinden diğer eşleştirilmiş cihazlara aktarıldığını belirtebilirsiniz.
- **Veriler aktarım sırasında şifreleniyor mu?** Evet (`wss://` + AES-256-GCM).
- **Kullanıcılar verilerinin silinmesini talep edebilir mi?** Evet (`Bilgi (i) → Tüm Verileri Sil` ile uygulama içi kalıcı silme).

### C. Sağlık Uygulamaları Beyanı (Health Apps Declaration)
- **Kategori seçimi:**
  - `Sağlık takibi ve hastalık yönetimi` / `Health & fitness — Disease / chronic condition management & health log` (sadece ölçüm günlüğü).
- **Tıbbi cihaz mı? (Medical device):** **Hayır (No).**
- **Telefon sensörleriyle doğrudan ölçüm yapıyor mu?** **Hayır (No)** — Yalnızca harici sertifikalı tansiyon/şeker cihazlarının LCD ekranını okuyarak kullanıcının onayladığı değeri kaydeder.

### D. Reklam / Hedef Kitle / İçerik Derecelendirmesi
- **Reklam içeriyor mu?** Hayır.
- **Hedef kitle:** 18+ (yetişkinler ve yaşlı aile bireyleri).
- **Uygulama erişimi (App Access):** Giriş/hesap gerektirmez; tüm özellikler doğrudan kullanılabilir.
- **Kategori:** Sağlık ve Fitness (Health & Fitness).
- **İçerik derecelendirmesi (IARC):** Şiddet, kumar, kullanıcılar arası halka açık sohbet yok → `PEGI 3 / Everyone`.

---

## 4. `FOREGROUND_SERVICE_DATA_SYNC` Beyanı ve 30 Saniyelik Video Senaryosu

Android 14+ üzerinde Play Console `FOREGROUND_SERVICE_DATA_SYNC` izni için kısa açıklama ve ekran kaydı videosu ister.

### Play Console Açıklama Metni (EN)
```text
Aile Sağlık uses a foreground service of type dataSync only after the user explicitly creates or joins an encrypted family circle via QR code. It maintains a persistent TLS WebSocket (wss://) listener to public Nostr relays so paired family members immediately receive end-to-end encrypted blood pressure and blood glucose measurement notifications (including critical high/low alerts) even when the app is in the background. Users can stop syncing anytime by leaving the circle or tapping "Delete All Data" in the Info screen.
```

### 30 Saniyelik Ekran Kaydı Video Senaryosu
1. **0–5 sn:** Uygulamayı aç, "Aile Çemberi" (Family Circle) ekranına git.
2. **5–12 sn:** Bir aile çemberi oluştur (veya ikinci telefondan QR kodu okut) — şifreli bağlantı aktif durumunu ve röle sayacını göster.
3. **12–20 sn:** Bildirim panelini aşağı çek; `"Aile Sağlık senkronizasyon servisi"` kalıcı düşük öncelikli bildirimini göster.
4. **20–26 sn:** Diğer telefondan örnek bir tansiyon ölçümü kaydet (`125/80 mmHg`) ve ana telefona anlık bildirim düştüğünü göster.
5. **26–30 sn:** Uygulamada `Bilgi (i)` ekranına girerek `"Tüm Verileri Sil"` ile servisin ve verilerin kapatılabildiğini göster.

---

## 5. Yükleme Kontrol Listesi
- [ ] Play Console → *App Integrity / Play App Signing* etkinleştirin ve `app/build/outputs/bundle/release/app-release.aab` dosyasını **Dahili Test (Internal Testing)** kanalına yükleyin.
- [ ] `keystore/aile-saglik-upload.jks` ve `keystore.properties` dosyalarını **güvenli bir yere (şifreli USB / parola yöneticisi)** yedekleyin; asla Git'e yüklemeyin.
- [ ] En az 2–4 adet gerçek cihaz ekran görüntüsü (Kolay Mod, Kamera OCR Çekimi, Onay/Uyarı Ekranı, Aile Paneli) ekleyin. *(1080×2400 önerilir, PNG/JPG.)*
- [ ] Yeni kişisel geliştirici hesaplarında üretim (Production) öncesi Google'ın istediği **12 test kullanıcısı × 14 gün kapalı test** koşulunu tamamlayın.
