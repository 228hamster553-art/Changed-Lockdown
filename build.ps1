param(
    [switch]$IndexOnly,
    [switch]$Public,
    [string]$Prism = (Join-Path $env:APPDATA 'PrismLauncher'),
    [string]$JavaBin = 'D:\MCreator\jdk\bin',
    [string]$ChangedJar = (Join-Path $Prism 'instances\Lockdown-Test-Host\minecraft\mods\Changed-m1.20.1-v0.15.7-all.jar')
)
$ErrorActionPreference = 'Stop'
$libs = Join-Path $Prism 'libraries'
$dependencies = @(
    'net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar'
    'net/minecraftforge/forge/1.20.1-47.4.32/forge-1.20.1-47.4.32-universal.jar'
    'net/minecraftforge/javafmllanguage/1.20.1-47.4.32/javafmllanguage-1.20.1-47.4.32.jar'
    'net/minecraftforge/forgespi/7.0.1/forgespi-7.0.1.jar'
    'org/apache/maven/maven-artifact/3.8.5/maven-artifact-3.8.5.jar'
    'it/unimi/dsi/fastutil/8.5.9/fastutil-8.5.9.jar'
    'net/minecraftforge/fmlcore/1.20.1-47.4.32/fmlcore-1.20.1-47.4.32.jar'
    'net/minecraftforge/fmlloader/1.20.1-47.4.32/fmlloader-1.20.1-47.4.32.jar'
    'net/minecraftforge/eventbus/6.2.33/eventbus-6.2.33.jar'
    'org/spongepowered/mixin/0.8.5/mixin-0.8.5.jar'
    'com/mojang/brigadier/1.1.8/brigadier-1.1.8.jar'
    'com/mojang/datafixerupper/6.0.8/datafixerupper-6.0.8.jar'
    'com/mojang/authlib/4.0.43/authlib-4.0.43.jar'
    'com/google/guava/guava/31.1-jre/guava-31.1-jre.jar'
    'com/google/code/gson/gson/2.10/gson-2.10.jar'
    'com/electronwill/night-config/core/3.6.4/core-3.6.4.jar'
    'com/electronwill/night-config/toml/3.6.4/toml-3.6.4.jar'
    'io/netty/netty-transport/4.1.82.Final/netty-transport-4.1.82.Final.jar'
    'io/netty/netty-buffer/4.1.82.Final/netty-buffer-4.1.82.Final.jar'
    'io/netty/netty-common/4.1.82.Final/netty-common-4.1.82.Final.jar'
    'net/minecraftforge/mergetool/1.1.5/mergetool-1.1.5-api.jar'
    'org/lwjgl/lwjgl-glfw/3.3.1/lwjgl-glfw-3.3.1.jar'
    'org/lwjgl/lwjgl-opengl/3.3.1/lwjgl-opengl-3.3.1.jar'
    'org/joml/joml/1.10.5/joml-1.10.5.jar'
    'org/jetbrains/annotations/24.1.0/annotations-24.1.0.jar'
) | ForEach-Object { Join-Path $libs $_ }
$embedded = @(
    @{ group = 'link.e4mc'; artifact = 'e4mc-forge'; version = '6.2.3'
       url = 'https://cdn.modrinth.com/data/qANg5Jrr/versions/VYizGDdc/e4mc-forge-6.2.3.jar'
       sha512 = 'FEF5B5A489A26410D51AA8FFA07B7E24B164797C91A33565603CFC16B61F68D7DAE071C147C3AA3260108543A35B812F2C636E79B56E5B1339E72950A874C621' }
    @{ group = 'de.maxhenkel.voicechat'; artifact = 'voicechat-forge'; version = '1.20.1-2.6.28'
       sha512 = 'A4559A194B00BB9847341AF7A3586BF0D14A2E273160EB954D5CA88CEA8A87BCB1459A2934EFD0EAE9F3EE73CAC97EEBF23E8A61BF4BECB3A7011FF2C12CDC47' }
    @{ group = 'com.sonicether.soundphysics'; artifact = 'sound-physics-remastered-forge'; version = '1.20.1-1.5.1'
       sha512 = '5509A7B51EC1D57AAE2AF0A0200BDA474539FCFE28303F3FF0158BA95B8E7A88AE023D8A9BD97D4626A6A8CE809506E19CDCB05B76E8BE5BF8A0450C5D6A46B1' }
)
$embeddedJars = foreach ($mod in $embedded) {
    $file = Join-Path $PSScriptRoot "vendor/$($mod.artifact)-$($mod.version).jar"
    if ($mod.url -and !(Test-Path -LiteralPath $file)) {
        Invoke-WebRequest -Uri $mod.url -OutFile $file
    }
    if (!$IndexOnly -and (Get-FileHash -LiteralPath $file -Algorithm SHA512).Hash -ne $mod.sha512) { throw "Invalid embedded archive: $file" }
    $file
}
$classPath = ($dependencies + $ChangedJar + $embeddedJars) -join [IO.Path]::PathSeparator
if (!(Test-Path -LiteralPath $ChangedJar -PathType Leaf)) { throw "Changed JAR missing: $ChangedJar" }

if ($IndexOnly) {
    & (Join-Path $JavaBin 'java.exe') "-Dfile.encoding=UTF-8" (Join-Path $PSScriptRoot 'navigation/Index.java') $PSScriptRoot $classPath
    if ($LASTEXITCODE) { throw 'Navigation index failed.' }
    return
}

$build = Join-Path $PSScriptRoot 'build'
$classes = Join-Path $build ([Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$sources = @(rg --files (Join-Path $PSScriptRoot 'src/main/java') -g '*.java')
& (Join-Path $JavaBin 'javac.exe') --release 17 -encoding UTF-8 -proc:none -classpath $classPath -d $classes @sources
if ($LASTEXITCODE) { throw 'Java compilation failed.' }

$nested = Join-Path $classes 'META-INF/jarjar'
New-Item -ItemType Directory -Path $nested -Force | Out-Null
$metadata = foreach ($mod in $embedded) {
    $filename = "$($mod.artifact)-$($mod.version).jar"
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot "vendor/$filename") -Destination $nested
    @{
        identifier = @{ group = $mod.group; artifact = $mod.artifact }
        version = @{ range = "[$($mod.version)]"; artifactVersion = $mod.version }
        path = "META-INF/jarjar/$filename"
        isObfuscated = $false
    }
}
@{ jars = @($metadata) } | ConvertTo-Json -Depth 6 | Set-Content -Encoding ascii (Join-Path $nested 'metadata.json')

$manifest = Join-Path $build 'manifest.mf'
$music = Join-Path $classes 'assets/lockdown'
New-Item -ItemType Directory -Force -Path $music | Out-Null
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'tools/music.json') -Destination $music
Set-Content -LiteralPath $manifest -Encoding ascii -Value @('Manifest-Version: 1.0','MixinConfigs: lockdown.mixins.json','')
$resources = Join-Path $PSScriptRoot 'src/main/resources'
$artifact = Join-Path (Split-Path -Parent $PSScriptRoot) 'lockdown-0.21.1-forge-1.20.1.jar'
if ($Public) {
    $publicResources = Join-Path $build ([Guid]::NewGuid().ToString('N'))
    & robocopy $resources $publicResources /E /XF *.ogg /R:1 /W:1 /NFL /NDL /NJH /NJS /NC /NS | Out-Null
    if ($LASTEXITCODE -ge 8) { throw 'Could not stage public resources.' }
    $resources = $publicResources
    $artifact = Join-Path (Split-Path -Parent $PSScriptRoot) 'lockdown-0.21.1-public-forge-1.20.1.jar'
}
& (Join-Path $JavaBin 'jar.exe') --create --file $artifact --manifest $manifest -C $classes . -C $resources .
if ($LASTEXITCODE) { throw 'Packaging failed.' }
Get-Item -LiteralPath $artifact
