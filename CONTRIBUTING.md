# Katkıda Bulunma Rehberi / Contributing Guide

**Aile Sağlık** projesine katkıda bulunmak istediğiniz için teşekkürler! Bu proje tamamen açık kaynaklı, kar amacı gütmeyen ve sunucu maliyeti gerektirmeyen bir aile sağlık takip uygulamasıdır.

---

## Nasıl Katkıda Bulunabilirsiniz?

### 1. Yeni Dil Çevirisi Ekleme (Çok Kolay — `good first issue`)
1. `app/src/main/res/values-en/strings.xml` dosyasını kopyalayın.
2. Yeni dil klasörü oluşturun (ör. Almanca için `values-de/strings.xml`, Arapça için `values-ar/strings.xml`, İspanyolca için `values-es/strings.xml`).
3. Tüm `<string>` değerlerini çevirip Pull Request açın.

### 2. Tansiyon / Şeker Cihazı OCR İyileştirmeleri
Farklı marka cihazların (Omron, Beurer, Microlife, Braun, Accu-Chek, Contour Plus vb.) 7-segment LCD yerleşimleri farklı olabilir:
- Ayrıştırma mantığı: `app/src/main/java/io/github/pringless01/ailesaglik/ocr/MeasurementOcrParser.kt`
- Birim testleri: `app/src/test/java/io/github/pringless01/ailesaglik/MeasurementOcrParserTest.kt`
- Yeni bir cihaz düzeni için örnek `OcrTextBlock` test senaryosu ekleyerek PR gönderebilirsiniz.

### 3. Kod Katkısı ve Test Çalıştırma
```bash
# Birim testlerini çalıştır
./gradlew :app:testDebugUnitTest

# Debug APK derle
./gradlew :app:assembleDebug
```

Lütfen PR açmadan önce tüm birim testlerinin geçtiğinden emin olun. GitHub Actions CI her PR'da testleri otomatik çalıştırır.

## GitHub Sürümü Yayımlama

1. Hata düzeltmeleri için yama sürümünü (`0.24.1`), yeni özellikler için küçük sürümü (`0.25.0`) artırın. Her yayında `versionCode` değerini bir artırın ve README’deki sürümü güncelleyin.
2. `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease` komutuyla testleri çalıştırın ve release APK’sını derleyin. `apksigner verify --print-certs` ile imzayı önceki GitHub APK’sıyla karşılaştırın.
3. Sürüm commit’ini ve `v` önekli etiketi GitHub’a gönderin. Release’e evrensel APK’yı `aile-saglik-v<sürüm>-all.apk` adıyla ekleyin (GitHub dosyaları ada göre sıralar ve v0.25.0 ve öncesindeki güncelleyiciler ilk `.apk` dosyasını seçer; `-all` adı evrensel APK’nın başta kalmasını sağlar), ayrıca `aile-saglik-v<sürüm>-arm64-v8a.apk` ve `aile-saglik-v<sürüm>-armeabi-v7a.apk` dosyalarını ekleyin; yeni sürümler cihaza uygun küçük APK’yı otomatik seçer. Sürüm notlarını da ekleyin. Yayımladıktan sonra `Latest` sayfasında doğru sürümün ve APK’nın göründüğünü kontrol edin.
