# Aile Sağlık / Family Health

**Büyüklerimiz için fotoğraf ile otomatik tansiyon ve kan şekeri kaydeden, sunucusuz (0 TL maliyetli) ve uçtan uca şifreli açık kaynaklı aile sağlık takip uygulaması.**

*An open-source, serverless Android app for elderly parents and families to record blood pressure and blood glucose by taking a photo, synced over public Nostr relays with end-to-end encryption and instant notifications.*

---

## Neden Aile Sağlık? / Why Family Health?

Büyüklerimiz her gün tansiyon ve kan şekeri ölçüyor; ancak bu değerleri akılda tutmak, deftere yazmak veya aile bireylerine tek tek haber vermek hem yorucu hem de hataya açık. **Aile Sağlık**, kar amacı gütmeyen ve **hiçbir merkezi sunucu maliyeti gerektirmeyen** açık kaynaklı bir çözüm sunar:

- **Tek Tuşla Fotoğraftan Okuma (On-Device OCR):** Tansiyon veya şeker cihazının ekran fotoğrafını çekin; uygulama cihaz üzerinde tamamen çevrimdışı (CameraX + ML Kit) olarak 7-segment LCD rakamlarını okuyup büyük puntolarla onay ekranına getirir.
- **Sunucusuz Açık Ağ Senkronizasyonu (0 TL):** Kendi sunucunuzu kurmanıza veya hesap açmanıza gerek yok. Veriler ücretsiz açık **Nostr Relay Ağı** üzerinden birden fazla düğüme yedekli olarak iletilir.
- **Uçtan Uca Gizlilik (AES-256-GCM + BIP-340):** Aile çemberi oluşturulduğunda üretilen 256-bit gizli anahtar yalnızca **QR kod** ile aile üyelerinin cihazlarına aktarılır. Açık ağdaki düğümler sağlık verilerini okuyamaz.
- **QR Kod ile 2 Saniyede Eşleştirme:** E-posta, şifre veya telefon numarası yok. Bir kişi **Aile Çemberi** oluşturur, diğer aile bireyleri QR kodu tarayarak anında çembere katılır.
- **Çoklu Üye & Karşılıklı Paylaşım:** Birden fazla aile üyesi aynı çemberde birbirinin ölçümlerini takip edebilir ve kendi ölçümlerini paylaşabilir.
- **Anlık Bildirimler & Kritik Eşik Uyarıları:** Yeni ölçüm girildiğinde aile bireylerine anlık bildirim gider; kritik yüksek/düşük değerlerde yüksek öncelikli uyarı gösterilir.
- **İki Arayüz Modu:**
  - **Kolay Mod (Ölçüm Yapan):** Devasa yüksek kontrastlı butonlar, sade akış.
  - **Aile Takip Modu:** Üye filtreli zaman akışı, renkli durum rozetleri (`Normal`, `Sınırda`, `Yüksek`, `Düşük`) ve senkronizasyon göstergesi.
- **Çoklu Dil Desteği:** Türkçe ve İngilizce yerleşik destek (yeni diller kolayca eklenebilir).

---

## Mimari / Architecture

```mermaid
flowchart LR
    subgraph Measurer["Ölçüm Yapan Cihaz"]
        CAM["CameraX + LCD Kılavuzu"] --> PRE["LCD Kontrast Ön İşleme"]
        PRE --> ML["ML Kit OCR (Offline)"]
        ML --> PARSER["MeasurementOcrParser\n(SYS/DIA/PUL & mg/dL)"]
        PARSER --> DB1[("Room DB")]
        DB1 --> SYNC1["AES-256-GCM +\nNostr NIP-01 (secp256k1)"]
    end

    subgraph OpenNetwork["Açık Nostr Relay Ağı (0 TL)"]
        R1["relay.damus.io"]
        R2["nos.lol"]
        R3["relay.primal.net"]
        R4["relay.snort.social"]
    end

    subgraph Family["Aile Üyeleri (Çoklu Cihaz)"]
        SYNC2["NostrRelayPool +\nFamilySyncService / WorkManager"] --> DB2[("Room DB")]
        DB2 --> NOTIF["Anlık Bildirim &\nKritik Değer Uyarısı"]
    end

    SYNC1 <-->|WSS| R1
    SYNC1 <-->|WSS| R2
    SYNC1 <-->|WSS| R3
    SYNC1 <-->|WSS| R4
    R1 <-->|WSS| SYNC2
    R2 <-->|WSS| SYNC2
    R3 <-->|WSS| SYNC2
    R4 <-->|WSS| SYNC2
```

---

## Teknoloji Yığını / Tech Stack

- **Dil & Arayüz:** Kotlin, Jetpack Compose, Material 3, Navigation Compose
- **Kamera & On-Device OCR / QR:** CameraX (`camera-core`, `camera-view`, `camera-mlkit-vision`), Google ML Kit Text Recognition & Barcode Scanning, ZXing Core
- **Yerel Depolama (Offline-First):** Room, Jetpack DataStore
- **Sunucusuz Ağ & Kriptografi:** OkHttp WebSockets, `secp256k1-kmp` (BIP-340 Schnorr), AES-256-GCM (`javax.crypto`), Kotlinx Serialization
- **Arka Plan Senkronizasyonu:** Foreground Service (`dataSync`) + WorkManager

---

## Kurulum ve Geliştirme / Build & Run

```bash
# Birim testlerini çalıştır (OCR ayrıştırıcı, AES-GCM/QR, Nostr NIP-01, eşik değerlendirme)
./gradlew :app:testDebugUnitTest

# Debug APK derle
./gradlew :app:assembleDebug
```

> **Gereksinimler:** Android Studio (AGP 9.1+), JDK 17+, Android SDK 36 (`minSdk = 24`).

---

## Katkıda Bulunma / Contributing

Bu proje tamamen açık kaynaklı ve kar amacı gütmeyen bir topluluk girişimidir. Özellikle şu alanlarda katkılarınızı bekliyoruz:
- Farklı tansiyon ve şeker cihazlarının 7-segment LCD ekranları için OCR doğruluk iyileştirmeleri
- Yeni dil çevirileri (`app/src/main/res/values-xx/strings.xml`)
- Doktor raporu (PDF/CSV) dışa aktarımı ve ilaç/ölçüm hatırlatıcıları
- Erişilebilirlik (TalkBack, sesli onay, yazı tipi ölçekleme) geliştirmeleri

Issue açabilir veya Pull Request gönderebilirsiniz!

---

## Lisans / License

Bu proje [MIT Lisansı](LICENSE) ile lisanslanmıştır.

> **Tıbbi Uyarı / Medical Disclaimer:** Bu uygulama yalnızca kişisel/aile içi ölçüm kaydı ve takibi içindir; tıbbi tanı veya tedavi yerine geçmez.
