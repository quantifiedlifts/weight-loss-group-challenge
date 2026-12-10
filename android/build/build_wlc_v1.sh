#!/bin/bash
# Weight Loss Group Challenge v1.0.22 (vc23) — native Kotlin/Views, manual
# aapt2/kotlinc/d8/bundletool build (mirrors QE v1.0, no Gradle).
# Framework-only: no androidx, no third-party libs — HttpURLConnection +
# org.json talk to Supabase REST directly. d8 (not R8) for v1.0.
# Outputs (AAB + universal APK, signed, WLC upload key):
#   ~/workspace/your_files/weight-loss-group-challenge-v1.0.22.aab
#   ~/workspace/your_files/weight-loss-group-challenge-v1.0.22.apk
set -e
set -o pipefail
export JAVA_HOME=$HOME/workspace/.android-sdk-dl/jdk-17.0.21+9
export PATH=$JAVA_HOME/bin:$PATH
mkdir -p $HOME/workspace/.tmp-build
export TMPDIR=$HOME/workspace/.tmp-build
N=${HOME}/workspace/quantified-fat-loss/android
B=$N/build/wlc-v116
SDK=${HOME}/workspace/android-sdk
BT=$SDK/build-tools/34.0.0
OUT=${HOME}/workspace/your_files
rm -rf $B/flats $B/gen $B/classes $B/dex_out $B/module $B/linked.apk $B/module.zip $B/linked_extract $B/app-release-unsigned.aab $B/app-release.aab $B/app-release.apks $B/universal.apk
mkdir -p $B/flats $B/gen $B/classes $B/dex_out $B/module
SRC=$N/src
# compile resources
$BT/aapt2 compile --dir $SRC/res -o $B/flats.zip
mkdir -p $B/flats && cd $B/flats && unzip -o -q ../flats.zip && cd ~
# link (proto format, R.java)
$BT/aapt2 link --proto-format -o $B/linked.apk --manifest $SRC/AndroidManifest.xml -I $SDK/platforms/android-36/android.jar --auto-add-overlay --java $B/gen $B/flats/*.flat
# kotlinc from gradle embeddable jars
CP=$(find ${HOME}/workspace/gradle-8.5/lib -maxdepth 1 -name '*.jar' | tr '\n' ':')
java -cp "$CP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -cp $SDK/platforms/android-36/android.jar:${HOME}/workspace/gradle-8.5/lib/kotlin-stdlib-1.9.20.jar -d $B/app.jar $SRC/java/com/weightlossgroupchallenge/app/*.kt $B/gen/com/weightlossgroupchallenge/app/R.java 2>&1 | tee $B/kotlinc.log
# d8 — multidex via a main-dex-list (same pattern as QE v1.0).
unzip -l $B/app.jar | awk '{print $4}' | grep '^com/weightlossgroupchallenge/app/.*\.class$' > $B/main-dex-list.txt
$BT/d8 --lib $SDK/platforms/android-36/android.jar --main-dex-list $B/main-dex-list.txt --output $B/dex_out $B/app.jar ${HOME}/workspace/gradle-8.5/lib/kotlin-stdlib-1.9.20.jar 2>&1 | tee $B/d8.log
# module zip
mkdir -p $B/module/manifest $B/module/dex $B/module/res $B/module/assets $B/module/lib
cd $B && unzip -o -q linked.apk -d linked_extract
cp linked_extract/AndroidManifest.xml module/manifest/AndroidManifest.xml
cp linked_extract/resources.pb module/resources.pb
if [ -d linked_extract/res ]; then cp -r linked_extract/res/* module/res/; fi
cp dex_out/classes*.dex module/dex/
cd $B/module && zip -r -q ../module.zip manifest dex res assets lib resources.pb
cd ~
# bundletool
java -jar ${HOME}/workspace/android-quantified-lifts/bundletool.jar build-bundle --modules $B/module.zip --output $B/app-release-unsigned.aab --config $N/build/BundleConfig.json
# sign with the WLC upload key (NEW key, never QL's or QE's)
cat $N/keys/storepass.txt | $JAVA_HOME/bin/jarsigner -keystore $N/keys/upload.keystore -signedjar $B/app-release.aab $B/app-release-unsigned.aab upload 2>&1 | tee $B/sign.log
ls -lh $B/app-release.aab
cp $B/app-release.aab $OUT/weight-loss-group-challenge-v1.0.22.aab
ls -lh $OUT/weight-loss-group-challenge-v1.0.22.aab
# Universal APK (one APK for all devices, signed with the WLC key)
# NOTE (2026-12-09): sign the APK with apksigner, NOT jarsigner. jarsigner
# only adds v1 signatures, and targetSdk 36 requires v2+ — the v1-only APK
# failed to install on Matt's phone ("App not installed"). apksigner adds
# v2+v3. Verify with: apksigner verify --verbose <apk>
java -jar ${HOME}/workspace/android-quantified-lifts/bundletool.jar build-apks --bundle=$B/app-release.aab --output=$B/app-release.apks --mode=universal
unzip -o -q $B/app-release.apks universal.apk -d $B
export PATH=$JAVA_HOME/bin:$PATH
$BT/apksigner sign --ks $N/keys/upload.keystore --ks-key-alias upload --ks-pass file:$N/keys/storepass.txt --out $OUT/weight-loss-group-challenge-v1.0.22.apk $B/universal.apk 2>&1 | tee $B/sign-apk.log
$BT/apksigner verify --verbose $OUT/weight-loss-group-challenge-v1.0.22.apk 2>&1 | tee -a $B/sign-apk.log
ls -lh $OUT/weight-loss-group-challenge-v1.0.22.aab $OUT/weight-loss-group-challenge-v1.0.22.apk
