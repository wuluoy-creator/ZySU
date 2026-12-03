# Kurulum, güncelleme ve kurtarma

[Türkçe](../README.md) · [Diğer diller](../../README.md)

## Kurulumdan önce

- ARM64 cihaz, Android 12 (API 31) veya üzeri ve Linux 6.1 veya üzeri çekirdek gerekir. Paketteki LKM'ler `android14-6.1`, `android15-6.6`, `android16-6.12` ve `android17-6.18` için derlenir.
- Önyükleme bölümlerine yazabildiğinizden ve gerekirse bu bölümleri geri yükleyebildiğinizden emin olun. Genellikle önyükleyici kilidinin açık olması gerekir. Hedef sistem yazılımına ait orijinal imajları saklayın.
- Çalışan çekirdeği `adb shell uname -r` ile kontrol edin. A/B cihazlarda etkin yuvayı `adb shell getprop ro.boot.slot_suffix` ile öğrenebilirsiniz. OTA'nın hedef yuvası için o yuvadaki yazılıma ait KMI'yi ve imajları kullanın.

## Önyükleme imajını yamalama

1. Manager APK'sını yükleyin ve ana ekrandaki durum kartından kurulum sayfasını açın. Actions derlemesinden `Manager-arm64-v8a` çıktısını indirin. [Sürüm APK'sı](https://github.com/wuluoy-creator/ZySU/releases/latest) · [Derleme kılavuzu (İngilizce)](../../en/development/build.md)
2. Sistem ramdisk'inin bulunduğu bölüme göre orijinal `boot.img` veya `init_boot.img` dosyasını seçin. Yerleşik LKM'yi kullanın veya hedef çekirdek için derlenmiş bir `.ko` dosyası seçin.
3. Standart yama ksuinit'i ve LKM'yi ramdisk'e ekler. Manager seçim isterse hedef yazılımın KMI'sini girin. `init_boot.img` için aynı yazılımın `boot.img` dosyasındaki çekirdeği kontrol edin.
4. Gerekiyorsa SuperKey'i ayarlayın ve yamayı uygulayın. Yamalı dosya cihazdaki `Download` dizinine kaydedilir. Dosya adı kurulum günlüğünde yer alır.
5. İmajı cihazın desteklediği araçla doğru bölüme ve yuvaya yazın, ardından yeniden başlatın.

İndirme seçeneği, HTTPS üzerinden erişilen bir sistem yazılımı arşivinden imaj çıkarıp yamalayabilir. Yazılım sürümünü doğrulayın ve Manager'ın tespit ettiği bölümlerden hedefi seçin.

## Doğrudan kurulum ve LKM'yi boot çekirdeğine yerleştirme

- Root erişimi varsa Manager etkin yuvaya doğrudan yazabilir. A/B cihazda OTA hedef yuvaya yazıldıktan sonra, yeniden başlatmadan önce etkin olmayan yuvaya kurulum yapabilirsiniz. Yeniden başlatmadan önce hedefi ve sonucu günlükte kontrol edin.
- Yerel dosya ve iki doğrudan kurulum seçeneğiyle LKM çekirdeğe yerleştirilebilir. Bunun için ARM64 çekirdeği içeren `boot.img` veya `boot` bölümü gerekir. İmaj biçimi, çekirdek sembolleri ve ABI kontrol edilir. Yöntem değiştirildiğinde aynı yuvadaki eski ramdisk yamaları da temizlenebilir. Günlükte belirtilen bölümlere ait orijinal imajları saklayın.

## Yeniden başlatma ve güncelleme

Ana ekrandan çekirdek modülünün yüklendiğini doğrulayın ve imzası eşleşen Manager ile kimlik doğrulamayı tamamlayın. Kurulumda SuperKey ayarladıysanız yapılandırdığınız kimlik doğrulama yöntemini kullanın. Gerekirse ksud kartına dokunup APK'daki ksud'u eşitleyin, ardından gerekli uygulamalara root izni verin.

Manager, `wuluoy-creator/ZySU` deposundaki resmî sürümleri denetler. APK güncellendikten sonra gerekirse ksud'u eşitleyin. Çekirdek modülünü güncellemek için yeni LKM ile önyükleme imajını yamalayın, yazın ve yeniden başlatın. OTA'dan sonra hedef yazılımı ve KMI'yi tekrar kontrol edin. `ZySU-Releases` adresini kullanan eski bir APK varsa yeni adresle derlenmiş sürümü elle yükleyin. Mevcut kurulumun üzerine güncelleme için aynı imza ve daha yüksek sürüm kodu gerekir.

## Kurtarma ve kaldırma

- Orijinal imajı geri yükleme işlemi eşleşen yedeği kullanır. Standart ramdisk kurulumu ayrıca yama temizlenerek geri alınabilir. APK'yı silmek yalnızca Manager'ı kaldırır.
- Kalıcı kaldırma, kullanıcı alanı dosyalarını ve modülleri siler, önyükleme imajını geri yüklemeyi dener, Manager'ı kaldırır ve yeniden başlatma ister. Geri yükleme başarısız olsa da işlem devam eder. Başlamadan önce orijinal imajları ve harici kurtarma aracını hazırlayın.
- Bir modül açılışı engelliyorsa cihaz başlarken ses kısma tuşuna en az üç kez basın. Çekirdek tuşa basıldığını algılarsa ksud güvenli modda modülleri devre dışı bırakır. Cihaz hâlâ açılmıyorsa değiştirilen bölüm ve yuvaya orijinal imajları harici araçla geri yazın.

Hata bildirirken sistem yazılımını, `uname -r` çıktısını, KMI'yi, Manager / ksud / çekirdek modülü sürümlerini, kurulum yöntemini ve günlükleri ekleyin. [Hata bildir](https://github.com/wuluoy-creator/ZySU/issues) · [Sorun giderme (Çince)](../../zh/guide/troubleshooting.md)
