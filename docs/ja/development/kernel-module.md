# カーネルモジュールのビルド

[日本語](../README.md) · [他の言語](../../README.md)

ZySU は ARM64、Linux 6.1 以降向けに `kernelsu.ko` をビルドします。ビルド設定は `CONFIG_KSU=m` です。

## GKI DDK を使う

Actions で **Build LKM for KernelSU** を実行し、対象のカーネルに合う KMI を選びます。`<KMI>-lkm` から `<KMI>_kernelsu.ko` を取得できます。`all` では `android14-6.1`、`android15-6.6`、`android16-6.12`、`android17-6.18` をビルドします。 [LKM ワークフロー](../../../.github/workflows/build-lkm.yml) · [KMI 一覧](../../../scripts/supported-kmis.txt)

## 端末のカーネルツリーを使う

1. Linux に Git、Make、Clang/LLVM と、端末のカーネルに必要なツールチェーンを用意します。端末用の設定でカーネルをビルドし、生成ヘッダー、シンボル情報、strip 前の `vmlinux` を残します。
2. ZySU をチェックアウトする際は、`kernel/include/uapi` が `../../uapi` を指すシンボリックリンクになるようにします。Windows では Linux や WSL でチェックアウトできます。
3. `KDIR` をカーネルのビルドディレクトリに置き換え、ZySU のルートで実行します。カーネルを `O=out` でビルドした場合は、その `out` を指定します。

```sh
export KDIR=/absolute/path/to/kernel/out
export PATH="/absolute/path/to/clang/bin:$PATH"
export ARCH=arm64 LLVM=1 LLVM_IAS=1
export CROSS_COMPILE=aarch64-linux-gnu-
make -C kernel CC=clang CONFIG_KSU=m CONFIG_KSU_SUPERKEY=y
```

`make` は `vmlinux` に対してシンボルを検査し、`kernel/kernelsu.ko` を生成します。対象カーネルのモジュール設定、モジュール署名ポリシー、`CONFIG_HAVE_SYSCALL_TRACEPOINTS` を確認し、ファームウェアの合うイメージで読み込みと起動を検証します。 [Makefile](../../../kernel/Makefile) · [インストール](../guide/installation.md)

## Manager の認証設定

モジュールはビルド時に指定したパッケージ名と署名証明書で Manager を識別します。標準のパッケージ名は `com.zying.zysu` です。フォークで `applicationId` を変更した場合は、同じ値を `KSU_MANAGER_PACKAGE` に指定します。

手元の鍵で APK に署名する場合は、公開署名証明書の DER 形式でのバイト数と SHA-256 を `KSU_MANAGER_CERT_SIZE` と `KSU_MANAGER_CERT_SHA256` に指定します。署名用の Secrets を設定した Actions では同じキーストアから取得されます。 [APK の署名（英語）](../../en/development/build.md#apk-signing) · [Kbuild](../../../kernel/Kbuild)

上の例では SuperKey を有効にしています。モジュールのバージョンを指定する変数は `ZYSU_KERNEL_VERSION_NAME` と `ZYSU_KERNEL_VERSION_CODE` です。検証には Python 3 が必要です。 [Kconfig](../../../kernel/Kconfig)
