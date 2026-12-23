# BoitierTube side-by-side activation. Never writes, moves or deletes a user profile.
param([Parameter(Mandatory=$true)][string]$Request)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$requestFile = Get-Item -LiteralPath $Request
$session = $requestFile.Directory.FullName
$cache = $requestFile.Directory.Parent.Parent.FullName
$log = Join-Path $cache 'update.log'
function Trace([string]$event) {
    try { Add-Content -LiteralPath $log -Value "$(Get-Date -Format o) $event" -Encoding utf8 } catch { }
}
$lock = $null
$child = $null
try {
    if ($requestFile.Name -ne 'request.json' -or $requestFile.Length -gt 32768 -or $requestFile.Directory.Parent.Name -ne 'sessions') { throw 'Invalid request location' }
    $lock = [IO.File]::Open((Join-Path $cache 'activation.lock'), [IO.FileMode]::OpenOrCreate, [IO.FileAccess]::ReadWrite, [IO.FileShare]::None)
    $r = Get-Content -LiteralPath $Request -Raw | ConvertFrom-Json
    if ($r.directory -notmatch '^versions/[a-f0-9-]{36}/BoitierTube$') { throw 'Invalid version directory' }
    $allowed = @('Boitier Youtube Media.exe', 'BoitierTube.exe') | ForEach-Object {
        [IO.Path]::GetFullPath((Join-Path $cache ($r.directory + '/' + $_)))
    }
    $expected = [IO.Path]::GetFullPath($r.executable)
    if ($expected -notin $allowed) { throw 'Executable outside version directory' }
    if (-not (Test-Path -LiteralPath $expected -PathType Leaf)) { throw 'Missing prepared version' }
    if ($r.timeoutSeconds -lt 5 -or $r.timeoutSeconds -gt 180) { throw 'Invalid startup timeout' }
    if (-not ((Test-Path -LiteralPath (Join-Path $r.base 'BoitierTube.exe') -PathType Leaf) -or
              (Test-Path -LiteralPath (Join-Path $r.base 'Boitier Youtube Media.exe') -PathType Leaf))) { throw 'Missing base launcher' }
    [IO.File]::WriteAllText((Join-Path $session 'waiting'), 'ready')
    Trace 'installing : attente de fermeture ; ancienne version conservée'
    $old = Get-Process -Id $r.pid -ErrorAction SilentlyContinue
    if ($old -and -not $old.WaitForExit(300000)) { throw 'Application still running; update cancelled' }
    $env:BOITIERTUBE_UPDATE_BASE = $r.base
    $env:BOITIERTUBE_UPDATE_CHILD = '1'
    $env:BOITIERTUBE_UPDATE_REQUEST = $requestFile.FullName
    if ($null -eq $r.portableRoot) { Remove-Item Env:BOITIERTUBE_PORTABLE_ROOT -ErrorAction SilentlyContinue }
    else { $env:BOITIERTUBE_PORTABLE_ROOT = $r.portableRoot }
    $child = Start-Process -FilePath $expected -WorkingDirectory ([IO.Path]::GetDirectoryName($expected)) -PassThru
    $ready = Join-Path $session 'ready'
    $deadline = [DateTime]::UtcNow.AddSeconds($r.timeoutSeconds)
    while ([DateTime]::UtcNow -lt $deadline -and -not $child.HasExited) {
        if ((Test-Path -LiteralPath $ready) -and (Get-Content -LiteralPath $ready -Raw).Trim() -eq $r.version) {
            $pointer = Join-Path $cache 'active.json'
            $staged = Join-Path $session 'active.staged'
            @{version=$r.version;directory=$r.directory} | ConvertTo-Json -Compress | Set-Content -LiteralPath $staged -Encoding utf8
            if (Test-Path -LiteralPath $pointer) {
                [IO.File]::Replace($staged, $pointer, (Join-Path $session 'previous.json'))
            } else { [IO.File]::Move($staged, $pointer) }
            Trace 'idle : nouvelle version validée ; ancienne version conservée'
            exit 0
        }
        Start-Sleep -Milliseconds 250
        $child.Refresh()
    }
    throw 'Startup not acknowledged; returning to previous version'
} catch {
    Trace 'rollback : activation non validée ; sélection précédente conservée'
    if ($null -ne $child) {
        $child.Refresh()
        if (-not $child.HasExited) { $child.Kill(); $child.WaitForExit(15000) | Out-Null }
    }
    # No database rollback: no profile is replaced. Reopen the previous binary only after child exit.
    if ($null -ne $lock -and $null -ne $child -and $child.HasExited) {
        Remove-Item Env:BOITIERTUBE_UPDATE_REQUEST -ErrorAction SilentlyContinue
        if (Test-Path -LiteralPath $r.previous -PathType Leaf) {
            Start-Process -FilePath $r.previous -WorkingDirectory ([IO.Path]::GetDirectoryName($r.previous)) | Out-Null
        }
    }
    exit 1
} finally {
    if ($null -ne $lock) { $lock.Dispose() }
}
