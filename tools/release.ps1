$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
[Console]::InputEncoding = [System.Text.Encoding]::UTF8

$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$gradleFile = Join-Path $root "app\build.gradle.kts"
$repo = "ScarFace11/khl-matches"

$text = [IO.File]::ReadAllText($gradleFile, [Text.Encoding]::UTF8)
$codeMatch = [regex]::Match($text, 'versionCode\s*=\s*(\d+)')
$nameMatch = [regex]::Match($text, 'versionName\s*=\s*"([^"]+)"')
if (-not $codeMatch.Success -or -not $nameMatch.Success) {
    Write-Host "Не удалось прочитать версию из app/build.gradle.kts"
    exit 1
}
$oldCode = [int]$codeMatch.Groups[1].Value
$oldName = $nameMatch.Groups[1].Value

Write-Host ""
Write-Host "Текущая версия: $oldName (versionCode $oldCode)"
Write-Host ""

$newName = (Read-Host "Введите новую версию (например 1.6)").Trim()
if ($newName -notmatch '^\d+(\.\d+)*$') {
    Write-Host "Неверный формат. Нужно, например: 1.6"
    exit 1
}
if ($newName -eq $oldName) {
    Write-Host "Эта версия уже текущая. Введите другую."
    exit 1
}
$newCode = $oldCode + 1

Write-Host ""
Write-Host "Что нового в версии $newName ?"
Write-Host "Пишите по одной строке. Пустая строка — закончить."
$lines = @()
while ($true) {
    $line = Read-Host "-"
    if ([string]::IsNullOrWhiteSpace($line)) { break }
    $lines += ("- " + $line.Trim())
}
if ($lines.Count -eq 0) {
    Write-Host "Список изменений пустой."
    exit 1
}
$body = ($lines -join "`n")

Write-Host ""
Write-Host "Версия: $newName (versionCode $newCode)"
Write-Host "Изменения:"
Write-Host $body
Write-Host ""
$confirm = Read-Host "Собрать и выложить релиз? (y/n)"
if ($confirm -notmatch '^[yYдД]') {
    Write-Host "Отменено."
    exit 0
}

# Update version in build.gradle.kts
$text = [regex]::Replace($text, 'versionCode\s*=\s*\d+', "versionCode = $newCode")
$text = [regex]::Replace($text, 'versionName\s*=\s*"[^"]+"', "versionName = `"$newName`"")
[IO.File]::WriteAllText($gradleFile, $text, (New-Object System.Text.UTF8Encoding($false)))

Write-Host ""
Write-Host "Сборка APK..."
& (Join-Path $root "gradlew.bat") assembleRelease --console=plain
if ($LASTEXITCODE -ne 0) {
    Write-Host "Ошибка сборки. APK не создан."
    exit 1
}
$apk = Join-Path $root "app\build\outputs\apk\release\app-release.apk"
if (-not (Test-Path $apk)) {
    Write-Host "APK не найден."
    exit 1
}
Copy-Item $apk (Join-Path $root "Матчи-КХЛ.apk") -Force

# GitHub token from git credential
$cred = ("protocol=https`nhost=github.com`n`n" | git credential fill) -join "`n"
$token = ""
foreach ($l in ($cred -split "`n")) {
    if ($l -like "password=*") { $token = $l.Substring(9).Trim() }
}
if (-not $token) {
    Write-Host "Не найден вход в GitHub (git credential)."
    exit 1
}
$headers = @{
    Authorization = "Bearer $token"
    "User-Agent"  = "khl-release-script"
    Accept        = "application/vnd.github+json"
}

Write-Host ""
Write-Host "Отправка кода на GitHub..."
git add -A
git commit -m "Release v$newName" | Out-Null
git push origin main
if ($LASTEXITCODE -ne 0) {
    Write-Host "Не удалось отправить код на GitHub."
    exit 1
}

$releases = Invoke-RestMethod -Uri "https://api.github.com/repos/$repo/releases?per_page=30" -Headers $headers
$prev = $releases | Where-Object { $_.tag_name -ne "v$newName" } | Select-Object -First 1

$payload = @{
    tag_name         = "v$newName"
    target_commitish = "main"
    name             = "Матчи КХЛ $newName"
    body             = $body
    draft            = $false
    prerelease       = $false
} | ConvertTo-Json
$jsonBytes = [System.Text.Encoding]::UTF8.GetBytes($payload)
$release = Invoke-RestMethod -Method Post -Uri "https://api.github.com/repos/$repo/releases" -Headers $headers -ContentType "application/json; charset=utf-8" -Body $jsonBytes
Write-Host "Релиз создан: $($release.html_url)"

$uploadUrl = "https://uploads.github.com/repos/$repo/releases/$($release.id)/assets?name=Matches-KHL.apk"
Invoke-RestMethod -Method Post -Uri $uploadUrl -Headers $headers -ContentType "application/vnd.android.package-archive" -InFile $apk | Out-Null
Write-Host "APK загружен: Matches-KHL.apk"

if ($prev) {
    Write-Host ""
    $del = Read-Host "Удалить предыдущий релиз $($prev.tag_name)? (y/n)"
    if ($del -match '^[yYдД]') {
        Invoke-RestMethod -Method Delete -Uri "https://api.github.com/repos/$repo/releases/$($prev.id)" -Headers $headers
        Write-Host "Старый релиз $($prev.tag_name) удалён."
    }
}

Write-Host ""
Write-Host "Готово. Версия $newName выложена на GitHub."
