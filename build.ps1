#Requires -Version 7.3
param(
    [ValidateSet('both','phone','tv')][string]$Target='both',
    [string]$Jdk=$env:JAVA_HOME,
    [string]$Tools="$env:ANDROID_HOME\build-tools\35.0.0",
    [string]$Platform="$env:ANDROID_HOME\platforms\android-35",
    [string]$OutputDir="$PSScriptRoot\.build"
)
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
if (!$Jdk) { throw 'Set JAVA_HOME or pass -Jdk.' }
$bin=(Resolve-Path -LiteralPath "$Jdk\bin").Path
$bt=(Resolve-Path -LiteralPath $Tools).Path
$api=(Resolve-Path -LiteralPath "$Platform\android.jar").Path
foreach ($f in @("$bin\javac.exe","$bin\java.exe","$bin\jar.exe","$bin\keytool.exe","$bt\core-lambda-stubs.jar","$bt\lib\d8.jar","$bt\lib\apksigner.jar","$bt\aapt2.exe","$bt\zipalign.exe")) {
    if (!(Test-Path -LiteralPath $f -PathType Leaf)) {throw "Missing tool: $f"}
}
$targets=if ($Target -eq 'both') {'phone','tv'} else {$Target}
$packages=@{phone='cn.qsd.answerlab';tv='cn.qsd.tv'}
$signing=@{}
$mode='test'
$out=(New-Item -ItemType Directory -Force -Path $OutputDir).FullName
$run=Join-Path $out "$mode-$([guid]::NewGuid().ToString('N').Substring(0,8))"
New-Item -ItemType Directory -Path $run | Out-Null
foreach ($side in $targets) {
    $obj="$run\$side"
    New-Item -ItemType Directory -Path "$obj\classes","$obj\dex","$obj\tests","$obj\generated" | Out-Null
    Push-Location "$PSScriptRoot\$side"
    try {
        $rel=[IO.Path]::GetRelativePath($pwd.Path,$obj)
        if ($side -eq 'phone') {
            $logic='Rule.java','Feature.java','Pair.java','Timing.java','Session.java','Answer.java','CallScreen.java','AudioGate.java','PhoneBook.java','PhoneRinger.java','FinderTone.java'
            $tests=Get-ChildItem -File -Filter '*Test.java' | ForEach-Object Name
            & "$bin\javac.exe" '-J-Duser.language=en' -encoding UTF-8 -d "$obj\tests" @logic @tests
            foreach ($test in $tests) {
                & "$bin\java.exe" -ea -cp "$obj\tests" "cn.qsd.probe.$([IO.Path]::GetFileNameWithoutExtension($test))"
            }
        }
        & "$bt\aapt2.exe" compile --dir res -o "$rel\res.zip"
        $sources=@(Get-ChildItem -File -Filter '*.java' | Where-Object Name -NotLike '*Test.java' | ForEach-Object Name)
        $extra=@()
        if ($side -eq 'tv') {
            $extra=@('--java',"$rel\generated")
            $sources+="$obj\generated\cn\qsd\tv\R.java"
        }
        & "$bt\aapt2.exe" link -I $api --manifest AndroidManifest.xml @extra -o "$rel\raw.apk" "$rel\res.zip"
        & "$bin\javac.exe" '-J-Duser.language=en' -encoding UTF-8 -source 8 -target 8 -bootclasspath "$bt\core-lambda-stubs.jar;$api" -d "$obj\classes" @sources
        & "$bin\jar.exe" cf "$obj\code.jar" -C "$obj\classes" .
        & "$bin\java.exe" -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $api --output "$obj\dex" "$obj\code.jar"
        & "$bin\jar.exe" uf "$obj\raw.apk" -C "$obj\dex" classes.dex
        & "$bt\zipalign.exe" -f 4 "$rel\raw.apk" "$rel\aligned.apk"
        $ks="$obj\test.jks"
        $pw="$obj\test.pass"
        Set-Content -LiteralPath $pw -Value ([guid]::NewGuid().ToString('N')) -Encoding ascii
        & "$bin\keytool.exe" '-J-Duser.language=en' -genkeypair -keystore $ks -storepass:file $pw -keypass:file $pw -alias test -keyalg RSA -keysize 2048 -validity 365 -dname "CN=QSD $side TEST ONLY"
        $signing[$side]=@('--ks',$ks,'--ks-pass',"file:$pw")
        $params=$signing[$side]
        $version=if ($side -eq "phone") {22} else {20}
        $apk="$run\QSD-$side-0.$version-$mode.apk"
        & "$bin\java.exe" -jar "$bt\lib\apksigner.jar" sign @params --out $apk "$obj\aligned.apk"
        $result=& "$bin\java.exe" -jar "$bt\lib\apksigner.jar" verify --verbose --print-certs $apk
        $result
        & "$bt\zipalign.exe" -c 4 "$rel\..\$([IO.Path]::GetFileName($apk))"
        $meta=& "$bt\aapt2.exe" dump badging "$rel\..\$([IO.Path]::GetFileName($apk))"
        if (!$meta[0].StartsWith("package: name='$($packages[$side])' versionCode='$version' versionName='0.$version'")) {throw 'Package or version mismatch'}
        $meta[0]
        "PASS $apk"
    } finally {Pop-Location}
}

