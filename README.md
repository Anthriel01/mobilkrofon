# Mobilkrofon

Android 10 ve üstü ARM64 telefonlar için çevrimdışı Türkçe ve İngilizce ses kayıt ve dikte uygulaması. İlk hedef POCO X6. Uygulamada internet izni yoktur. Kayıtlar uygulamanın özel alanında kalır. Uygulama kaldırılmadan önce önemli sesleri ve metinleri Arşiv üzerinden dışarı aktarın.

## Kullanım

- İlk açılışta mikrofonu kullanın. Kontrol ekranı için sağa kaydırın veya sağ alttaki oka dokunun. Sola kaydırmak sade moda döner. Arayüz, çıktı türleri ve uzantılar sonraki açılışlarda hatırlanır.
- Gelişmiş modda süre, duraklatma, işaretleme, arşiv, dönüştürme ve ayarlar bulunur. Altyazı satırına dokunmak da işaret ekler.
- Ayarlarda yalnız ses, yalnız metin veya ikisini birden seçin. Ses 16 kHz mono kaydedilir. MP3 64 kb/sn, Ogg Opus 32 kb/sn, M4A AAC 48 kb/sn (32 kHz çıkış) veya WAV PCM16 seçilebilir. Metin için TXT, SRT veya VTT seçilebilir. Altyazı zamanları tahminidir.
- Canlı altyazı son beş kelimeye kadar tek satır gösterir. Yalnız ses modunda açık altyazılar metin olarak arşivlenmez. Uygulama içinden yalnız ses ve kapalı altyazı seçilirse model yüklenmez. Doğrudan yazma açıkken balondan başlatılan dikte, metni arşivlemeden de çalışır. Sözlük için her satıra bir düzeltme yazın, örneğin `poko=Poco`.
- **Ayarlar → Model** bölümünde varsayılan Türkçe + İngilizce modeli her konuşma parçasında dili otomatik belirler. Daha hafif ve hızlı Türkçe altyazı için SEDA seçilebilir. Modeller aynı anda yüklenmez. Çok kısa sözlerde ve tek cümle içinde dil değişiminde hatalar olabilir.
- **Her yerde kullan** için diğer uygulamaların üzerinde gösterme iznini açın. Balonu sürükleyerek taşıyın. Boştayken uzun basarak veya bildirimden kapatın.
- Android 13 ve üzerinde **Balonla yaz → Erişilebilirliği aç** yolundan **Mobilkrofon · Balonla yaz** hizmetini isteğe bağlı olarak etkinleştirin. Klavyeyi değiştirmek gerekmez. Hedef uygulamada yazı alanına dokunun. Balona dokunup konuşun, tekrar dokunup bitirin. Metin imlece eklenir, seçili metin varsa yerini alır. Mesaj gönderilmez. Android, uygulamanın eklemeyi kabul ettiğini bildirmez.
- Hizmet ekranın pencere içeriğine erişmez ve tuşları izlemez. Yazı alanı değiştiğinde, ekran kilitlendiğinde veya parola alanı algılandığında metin gönderilmez. Hizmet kapalıysa, cihaz Android 10–12 kullanıyorsa veya ilk dokunuşta yazı alanı yoksa yalnızca arşivlenen metin panoya kopyalanır. Doğrudan yazma gerçekleştiğinde panoya ek bir kopya bırakılmaz.
- Bekleyen balon görünür bir ön plan hizmeti ve bildirim kullanır. Mikrofon dalga göründüğünde dinler. Model henüz hazır değilse ses kısa süreli bir bellekte bekletilir. Kayıt bitince mikrofon ve model bırakılır. Balon kapatıldığı sırada devam eden kayıt bildirimden bitirilebilir.
- Arşivde ad veya konuşma içinde arayın. Zaman işaretleri ve metin sesle birlikte kaydedilmişse ilgili bölüme atlayabilirsiniz. Kısaltılmış kopya uzun ve çok sessiz aralıklardan orta kısmı çıkarır. Sonucu kontrol edin.
- OGG veya Opus dosyalarını Dosyalar üzerinden seçin veya paylaş menüsünden gönderin. Android cihazın çözebildiği kaynak dosyalar ayrı kopyaya dönüştürülür. Başarısız kayıt sonrası ham PCM kaldıysa sonraki açılışta kurtarma önerilir.

## Yerel derleme

JDK 17 veya 21, Android SDK 36, NDK 28.2.13676358, CMake 3.22.1. SDK yolunu Android Studio üzerinden veya ANDROID_HOME ile belirtin. Windows PowerShell ile proje kökünde çalıştırın.

```powershell
.\scripts\fetch-stt.ps1
.\gradlew.bat --no-daemon --max-workers=2 :app:testDebugUnitTest :app:assembleDebug
```

Model ve Android AAR dosyaları repoya eklenmez. Betik sabitlenmiş kaynakları indirip SHA-256 doğrulaması yapar. İlk derleme bağımlılıkları ve LAME kaynağı için ağ gerekir. Üretilen APK cihazda ek model indirmeden çalışacak şekilde paketlenir.

## Bileşenler

- [QiTV ASR Turkish Moonshine Medium](https://huggingface.co/ozankaraali/qitv-asr-tr-moonshine-mid) INT8, CC BY 4.0, iki işlemci iş parçacığı. [Silero VAD](https://github.com/snakers4/silero-vad) (MIT) konuşmayı ayırır. Canlı taslaklar yalnızca kayıt ekranı açık ve işlem kuyruğu kısa olduğunda hesaplanır. 12 saniyelik üst sınır kesintisiz konuşmada sözcükleri bölebilir. Sonuçlar doğal duraklarda ve kayıt bitiminde kesinleşir.
- [Seda v0.2](https://huggingface.co/atasoglu/seda-v0.2) standart 66M INT8, c32, tek iş parçacığı, greedy arama, CC BY-SA 4.0. Ek dil modeli veya otomatik noktalama kullanılmıyor.
- [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) 2.0.4, Apache 2.0. ONNX Runtime, MIT. Model bildirimleri ve kitaplık lisansları ayarlar ekranında.
- [LAME](https://lame.sourceforge.io/) 3.100, LGPL. CMake kaynağı doğrular ve ayrı paylaşılan kitaplık üretir. Kaynak adresi ve lisanslar assets/licenses altında.
- [Dikte](https://github.com/yusufipk/dikte) etkileşim araştırması için incelendi. Uygulama kodu bağımsız yazıldı.

## Fiziksel cihaz kontrolü

Önceki Türkçe sürümde POCO X6 5G üzerinde Android 16 ile beş cihaz testi ve 15 JVM testi geçti. WAV, MP3, OGG Opus ve M4A dosyaları üretilip tekrar çözüldü. 0.2.0 testleri Windows Tolga ve Zira sesleriyle Türkçe ve İngilizce ara sonuçları ve hedef ifadeleri, sessizlikte boş sonucu ve yalnız metin kaydını da denetler. Kişisel ses kullanılmaz. Test için aşağıdaki komutları yalnızca bağlı fiziksel telefonla kullanın.

```powershell
.\scripts\make-test-phrase.ps1
.\gradlew.bat --no-daemon --max-workers=2 :app:connectedDebugAndroidTest
```

0.2.0 için ayrıca boş bir notta balonla dikteyi deneyin. Metin bir kez eklenmeli. Başka bir yazı alanına geçince iki alana da eklenmemeli. İzin kapalıyken Ses + metin seçeneğinde çıktı panoda olmalı. Denemede kişisel bilgiler kullanmayın. Alt ortadaki balon beklerken mikrofonu açmaz. Soğuk başlangıçta ses yakalama, ilk tanıma sonucundan önce başlayabilir. Uzun süreli pil tüketimi, ekran kilidi, farklı WhatsApp dosyaları ve cihazlar arası paylaşım ayrıca sınanmalıdır.
