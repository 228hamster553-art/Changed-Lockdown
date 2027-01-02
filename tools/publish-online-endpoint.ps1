param(
    [Parameter(Mandatory = $true)][string]$Address,
    [Parameter(Mandatory = $true)][string]$Checkout
)
$ErrorActionPreference = 'Stop'
$branch = 'online-endpoint'
$remote = 'https://github.com/228hamster553-art/Changed-Lockdown.git'
$env:GIT_TERMINAL_PROMPT = '0'
$env:GCM_INTERACTIVE = 'Never'
if ($Address -notmatch '\Ahttps://[a-z0-9-]+\.trycloudflare\.com\z') { throw 'Unexpected Quick Tunnel URL.' }

if (!(Test-Path -LiteralPath (Join-Path $Checkout '.git') -PathType Container)) {
    New-Item -Path $Checkout -ItemType Directory -Force | Out-Null
    git -C $Checkout init -q -b $branch
    if ($LASTEXITCODE) { throw 'Cannot initialize the discovery checkout.' }
    git -C $Checkout remote add origin $remote
    if ($LASTEXITCODE) { throw 'Cannot set the discovery remote.' }
}

$target = git -C $Checkout remote get-url origin
if ($LASTEXITCODE -or $target -ne $remote) { throw 'Unexpected discovery remote.' }
$current = git -C $Checkout branch --show-current
if ($LASTEXITCODE -or $current -ne $branch) { throw 'Unexpected discovery branch.' }
$file = Join-Path $Checkout 'endpoint.json'

# Use the actual public reader before trying to write a branch. If the endpoint is
# already announced, double-clicking the launcher does not need GitHub credentials.
$publicUrl = "https://api.github.com/repos/228hamster553-art/Changed-Lockdown/contents/endpoint.json?ref=$branch"
function PublishedAddress {
    $publication = Invoke-RestMethod -Uri "$publicUrl&slot=$([DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds())" -TimeoutSec 6
    $decoded = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($publication.content)) | ConvertFrom-Json
    $decoded.url
}
try {
    if ((PublishedAddress) -eq $Address) { Write-Host 'Public discovery is already up to date.'; exit 0 }
} catch {}

$remoteBranch = git -C $Checkout ls-remote --exit-code origin "refs/heads/$branch"
$lookup = $LASTEXITCODE
if ($lookup -ne 0 -and $lookup -ne 2) { throw 'GitHub discovery branch is unreachable.' }
if ($remoteBranch) {
    git -C $Checkout fetch -q origin "refs/heads/$branch"
    if ($LASTEXITCODE) { throw 'Cannot fetch the public discovery branch.' }
    git -C $Checkout merge --ff-only FETCH_HEAD
    if ($LASTEXITCODE) { throw 'Cannot update the local discovery branch.' }
}

$json = @{ url = $Address } | ConvertTo-Json -Compress
[IO.File]::WriteAllText($file, $json + [Environment]::NewLine, [Text.Encoding]::ASCII)
git -C $Checkout add -- endpoint.json
if ($LASTEXITCODE) { throw 'Cannot prepare the discovery update.' }
git -C $Checkout diff --cached --quiet -- endpoint.json
if ($LASTEXITCODE -eq 1) {
    git -C $Checkout -c user.name='Changed Lockdown' -c user.email='lockdown@users.noreply.github.com' commit -qm 'Update active relay address' -- endpoint.json
    if ($LASTEXITCODE) { throw 'Cannot commit the discovery update.' }
} elseif ($LASTEXITCODE) { throw 'Cannot read the staged discovery update.' }
git -C $Checkout push origin "HEAD:refs/heads/$branch"
if ($LASTEXITCODE) { throw 'Cannot publish the new address on GitHub.' }

for ($attempt = 0; $attempt -lt 8; $attempt++) {
    try {
        if ((PublishedAddress) -eq $Address) { Write-Host 'Public discovery is ready.'; exit 0 }
    } catch {}
    Start-Sleep -Seconds 2
}
throw 'GitHub has accepted the update but it is not visible yet. Run the launcher again to confirm.'