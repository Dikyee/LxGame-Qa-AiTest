<!-- translated-from: README.md @ 1255f4722ae2 -->

<p align="center"><img src="../media/lxgameqa-icon.png" alt="LxGameQA" width="96" /></p>

# LxGameQA

[Mika](https://github.com/wangzan101/Mika) tabanlı Android yapay zekâ otomasyon yardımcısı. Kalibre edilmiş oyun kontrolleri, Jev kararları, elle yapılan dokunuşları kaydetme ve doğal dille tekrar oynatma sunar.

[English](../../README.md) · [简体中文](README.zh-CN.md) · [繁體中文](README.zh-Hant.md) · [日本語](README.ja.md) · [한국어](README.ko.md) · [Español](README.es.md) · [Türkçe](README.tr.md)

## Genel bakış

Sohbet, telefon kontrolü, tarayıcı, bellek, dosyalar ve Linux ortamını korur; oyun projeleri ve kayıt ekler. Hareket sürerken zıplama ve saldırı yapılabilir. Simge sağlanan ana işareti, karşılama ekranı tam görseli kullanır.

Mika hakkında, AI aramaları, WeChat, proaktif özellikler, başlangıçta kişisel yardımcı ve açık kaynak lisans girişleri gizlidir. Kod ve kayıtlı ayarlar korunur. Orijinal uygulama güncellemeleri kapalıdır; yeni güncelleme adresi yoktur.

## Başlangıç

Sağlanan APK'yı kurun veya derleyin. Araç çağırabilen ana modeli ve [telefon kontrolünü](../setup-guide.en.md) ayarlayın. Güncellemeden sonra helper veya Shizuku hizmetini yeniden başlatın. Oyun otomasyonunda proje, oyun ve yön seçin. Elle kayıt için Jev gerekmez.

Kurulum alt sınırı API 29, Android 10'dur. Telefon kontrolünün ek gereksinimleri vardır: devralınan rehber Android 12+, bağımsız arka plan odağı için Android 14+ önerir. Linux ortamı yalnızca arm64 içindir.

## Oyun ve Jev

Joystick merkezi, yarıçapı ve düğmeleri gerçek yerleşime göre kalibre edin; model karar modunda kendi Jev bağlantınızı yapılandırın. `skill` kısa beceri, `move` yönü tutma, `adaptive` adımlar arasında gözlem, `realtime` hareket sırasında niyet güncelleme, `probe` girişsiz gözlemdir. Önce gözlemi deneyin, sonra süre ve karar sayısını sınırlayın.

System One Bearer ve `state` kullanır. Görüntülü kararlar yapılandırılmış görüntü ve çoklu soru desteği gerektirir; anahtar veya ağ geçidi gömülü değildir. Ana model `phone_game_profiles` ve `phone_game_run` çağırır, Jev motor içinde karar verir; ayrı bir `jev` aracı değildir. Her karede yanıt garanti edilmez. [Sürekli kontrol](../dev/lxgameqa-realtime-control.md).

## Kaydedin, adıyla oynatın

Projede ana ekran oynatmasına izin verin, benzersiz ad ve başlangıç açıklaması girin. Oyunu hazırlayın, kaydı başlatın, hazırlık süresini bekleyin, işlemleri yapın ve durdurup kaydedin. Yeniden başlatma sonrası kayıtlar kalır; düzenleme, silme, JSON içe/dışa aktarma desteklenir.

Aynı başlangıç ve yerleşime dönüp bir kaydı bir kez oynatmasını isteyin. AI gerçek kimlikleri sorgulayıp `phone_game_replay` çağırır. Görüntü veya Jev gerekmez; geri sayım ve durdurma düğmesi gösterilir. `phone_game_stop` ortak durdurma yolunu kullanır; elle durdurmadan sonra ayarlarda yeniden etkinleştirin.

En fazla üç temas, kayıt başına 120 saniye ve 6000 olay; oynatma başına on tekrar ve toplam 120 saniye. helper tek bir doğrudan Type-B dokunmatik aygıta erişebilmelidir. `replay_complete` yalnızca giriş teslimini belirtir; `gameplayVerified=false` olur. [Kayıt rehberi](../LXGAMEQA_RECORDING.md).

## Derleme

JDK 17, Android SDK Platform 36, Gradle Wrapper 8.11.1 ve SDK yolunu hazırlayın.

```powershell
.\gradlew.bat :app:assemblePerf --max-workers=1 '-Pkotlin.daemon.jvmargs=-Xmx4g'
```

Linux/macOS: `./gradlew :app:assemblePerf`. perf hata ayıklanamaz ve yerel debug/test sertifikası kullanır; orijinal sürüm imzası değildir. Başka bilgisayarın farklı imzasıyla verileri koruyarak güncelleme yapılacağı varsayılmamalıdır. Çıktı: app/build/outputs/apk/perf/. [Derleme](../LXGAMEQA_BUILD.md).

## Doğrulama ve sınırlar

0.1.52 APK kaynağı `6e92a5b512f00123ec1a7207c67ae1714a3f08b3`'tür. Seçilen 165 core ve 42 Android JVM testi ile kaynak, imza, hizalama ve bütünlük denetimleri geçti; tüm depo testleri değildir. Gerçek cihaz, emülatör veya oyun denenmedi; kullanıcı doğrular.

Sanal ekranın `frame_unavailable` sorunu çözülmedi. Jev bu gözleme bağlıdır, ana ekran oynatması ayrı yol kullanır. Oyun, Android kullanıcısı, boyut ve dönüş aynı olmalıdır. Rastgele engeller ve başlangıç farkları sonucu değiştirir; genel oyun çözücüsü yoktur. Görüntüler yapılandırdığınız Jev'ye gider. Kayıtlarda anahtar, video veya görüntü yoktur; kaldırmadan önce dışa aktarın.

## Belgeler

[Kayıt](../LXGAMEQA_RECORDING.md) · [Sürekli kontrol](../dev/lxgameqa-realtime-control.md) · [Kısa eylemler](../dev/lxgameqa-game-automation.md) · [Derleme](../LXGAMEQA_BUILD.md) · [Teslim](../LXGAMEQA_RELEASE_0.1.52.md) · [Değişiklikler](../../LXGAMEQA_CHANGES.md) · [Mimari](../dev/architecture.md)

Model ve bilgi listeleri İngilizce ve Basitleştirilmiş Çince README'dedir. Devralınan Mika belgelerindeki ayar girişleri bu sürümde geçerli olmayabilir.

## Katkı

[Bu depoda](https://github.com/Dikyee/LxGame-Qa-AiTest/issues) sürüm, cihaz, Android, istek ve sonucu bildirin; eklerden kimlik bilgilerini ve kişisel verileri çıkarın. Teknik sözleşmeleri koruyun veya geçiş tasarlayın; testleri ve belgeleri güncelleyin. Üretilen listeleri `./gradlew updateReadme` ile, çevirileri ve parmak izlerini birlikte güncelleyin.

## Lisans ve teşekkür

wangzan101'in Mika `55f9d837e23c8aa8f0daf6d08228d0c7eb08db8d` (0.1.49/50) sürümünden özelleştirmedir; resmî sürüm değildir. Görsel özelleştirme için sağlanmıştır. [Apache-2.0](../../LICENSE), [NOTICE](../../NOTICE), [üçüncü taraf bildirimleri](../../licenses/THIRD_PARTY_NOTICES.md) korunur. Uyumluluk için `com.wangzan101.mika`, paketler, sınıflar, araçlar, yollar ve protokol anahtarları kalır. Güncel sürüm 0.1.52/53'tür.
