# Сборка модуля ядра

[Русский](../README.md) · [Другие языки](../../README.md)

ZySU собирает `kernelsu.ko` для ARM64 и Linux 6.1 или новее. Используйте конфигурацию `CONFIG_KSU=m`.

## Сборка с GKI DDK

Запустите **Build LKM for KernelSU** в Actions и выберите KMI целевого ядра. Скачайте `<KMI>_kernelsu.ko` из артефакта `<KMI>-lkm`. Пункт `all` собирает модули для `android14-6.1`, `android15-6.6`, `android16-6.12` и `android17-6.18`. [Сценарий сборки LKM](../../../.github/workflows/build-lkm.yml) · [Список KMI](../../../scripts/supported-kmis.txt)

## Сборка с ядром устройства

1. Подготовьте в Linux Git, Make, Clang/LLVM и инструменты, необходимые для ядра устройства. Сначала соберите ядро с конфигурацией устройства. Сохраните сгенерированные заголовки, сведения о символах и `vmlinux` до удаления отладочной информации.
2. Клонируйте весь репозиторий ZySU с поддержкой символических ссылок. Ссылка `kernel/include/uapi` должна указывать на `../../uapi`. В Windows можно клонировать репозиторий в Linux или WSL.
3. Выполните команды из корня ZySU, указав в `KDIR` каталог сборки ядра. Если использовали `O=out`, укажите этот каталог `out`.

```sh
export KDIR=/absolute/path/to/kernel/out
export PATH="/absolute/path/to/clang/bin:$PATH"
export ARCH=arm64 LLVM=1 LLVM_IAS=1
export CROSS_COMPILE=aarch64-linux-gnu-
make -C kernel CC=clang CONFIG_KSU=m CONFIG_KSU_SUPERKEY=y
```

`make` сверяет символы модуля с `vmlinux` и создаёт `kernel/kernelsu.ko`. Проверьте конфигурацию модулей, требования к их подписям и `CONFIG_HAVE_SYSCALL_TRACEPOINTS` целевого ядра. Проверьте загрузку модуля и запуск устройства с образом от подходящей прошивки. [Makefile](../../../kernel/Makefile) · [Установка](../guide/installation.md)

## Пакет и подпись Manager

Модуль определяет Manager по заданным при сборке имени пакета и сертификату подписи. Имя пакета по умолчанию — `com.zying.zysu`. Если в форке меняется `applicationId`, передайте то же значение в `KSU_MANAGER_PACKAGE`.

Если подписываете APK своим ключом, передайте размер публичного сертификата подписи в байтах DER и его SHA-256 в `KSU_MANAGER_CERT_SIZE` и `KSU_MANAGER_CERT_SHA256`. При настроенных секретах подписи Actions извлекает эти значения из того же хранилища ключей. [Подпись APK (на английском)](../../en/development/build.md#apk-signing) · [Kbuild](../../../kernel/Kbuild)

В примере включён SuperKey. Для задания версии модуля используйте `ZYSU_KERNEL_VERSION_NAME` и `ZYSU_KERNEL_VERSION_CODE`. Для их проверки требуется Python 3. [Kconfig](../../../kernel/Kconfig)
