# Çekirdek modülünü derleme

[Türkçe](../README.md) · [Diğer diller](../../README.md)

ZySU, ARM64 ve Linux 6.1 veya üzeri çekirdekler için `kernelsu.ko` dosyasını oluşturur. `CONFIG_KSU=m` yapılandırmasını kullanın.

## GKI DDK ile derleme

Actions'ta **Build LKM for KernelSU** iş akışını çalıştırın ve hedef çekirdeğe uyan KMI'yi seçin. `<KMI>-lkm` çıktısından `<KMI>_kernelsu.ko` dosyasını indirin. `all` seçeneği `android14-6.1`, `android15-6.6`, `android16-6.12` ve `android17-6.18` için derler. [LKM iş akışı](../../../.github/workflows/build-lkm.yml) · [KMI listesi](../../../scripts/supported-kmis.txt)

## Cihazın çekirdek kaynaklarıyla derleme

1. Linux'ta Git, Make, Clang/LLVM ve cihaz çekirdeği için gereken araç zincirini hazırlayın. Önce cihaz yapılandırmasıyla çekirdeği derleyin. Üretilen başlık dosyalarını, sembol bilgilerini ve sembolleri ayıklanmamış `vmlinux` dosyasını saklayın.
2. ZySU deposunu sembolik bağlantılar korunacak şekilde klonlayın. `kernel/include/uapi` bağlantısı `../../uapi` dizinini göstermelidir. Windows'ta Linux veya WSL ortamını kullanabilirsiniz.
3. `KDIR` değerini çekirdeğin derleme dizinine ayarlayıp komutları ZySU deposunun kökünde çalıştırın. Çekirdeği `O=out` ile derlediyseniz o `out` dizinini kullanın.

```sh
export KDIR=/absolute/path/to/kernel/out
export PATH="/absolute/path/to/clang/bin:$PATH"
export ARCH=arm64 LLVM=1 LLVM_IAS=1
export CROSS_COMPILE=aarch64-linux-gnu-
make -C kernel CC=clang CONFIG_KSU=m CONFIG_KSU_SUPERKEY=y
```

`make`, modül sembollerini `vmlinux` ile doğrular ve `kernel/kernelsu.ko` dosyasını oluşturur. Hedef çekirdekte modül yapılandırmasını, modül imzası politikasını ve `CONFIG_HAVE_SYSCALL_TRACEPOINTS` ayarını kontrol edin. Modülün yüklenmesini ve cihazın açılmasını eşleşen sistem imajıyla sınayın. [Makefile](../../../kernel/Makefile) · [Kurulum](../guide/installation.md)

## Manager kimliği

Modül, Manager'ı derleme sırasında belirlenen paket adı ve imza sertifikasıyla tanır. Varsayılan paket adı `com.zying.zysu` olduğundan, bir fork'ta `applicationId` değişirse aynı değeri `KSU_MANAGER_PACKAGE` olarak verin.

APK'yı kendi anahtarınızla imzalıyorsanız DER biçimindeki açık imza sertifikasının bayt cinsinden boyutunu `KSU_MANAGER_CERT_SIZE`, SHA-256 özetini `KSU_MANAGER_CERT_SHA256` olarak verin. İmza Secrets değerleri yapılandırıldığında Actions her ikisini de aynı anahtar deposundan alır. [APK imzalama (İngilizce)](../../en/development/build.md#apk-signing) · [Kbuild](../../../kernel/Kbuild)

Örnekte SuperKey etkindir. Çekirdek modülü sürümünü değiştirmek için `ZYSU_KERNEL_VERSION_NAME` ve `ZYSU_KERNEL_VERSION_CODE` kullanın. Sürüm doğrulaması için Python 3 gerekir. [Kconfig](../../../kernel/Kconfig)
