# Exercises the real activation helper with small .NET fixture executables; no personal profile.
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
trap {
    $detail = (($_ | Out-String) + $_.ScriptStackTrace) -replace '%', '%25' -replace "`r", '' -replace "`n", '%0A'
    Write-Host "::error::$detail"
    exit 1
}
$root = Join-Path $env:RUNNER_TEMP ('update-test-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $root | Out-Null
$csc = Join-Path $env:SystemRoot 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
$source = Join-Path $root 'Fixture.cs'
@'
using System;
using System.IO;
using System.Threading;
class Fixture {
    static void Main() {
        string request = Environment.GetEnvironmentVariable("BOITIERTUBE_UPDATE_REQUEST");
        if (String.IsNullOrEmpty(request)) {
            string marker = Environment.GetEnvironmentVariable("BOITIERTUBE_TEST_PREVIOUS_MARKER");
            if (!String.IsNullOrEmpty(marker)) File.WriteAllText(marker, "previous");
            return;
        }
        if (Environment.GetEnvironmentVariable("BOITIERTUBE_TEST_STARTUP_FAILURE") == "1") return;
        File.WriteAllText(Path.Combine(Path.GetDirectoryName(request), "ready"), "0.29.5");
        Thread.Sleep(2000);
    }
}
'@ | Set-Content -LiteralPath $source
$fixture = Join-Path $root 'Fixture.exe'
& $csc /nologo /target:exe "/out:$fixture" $source
if ($LASTEXITCODE -ne 0) { throw 'Fixture compilation failed' }
$script = (Resolve-Path shared/src/jvmMain/resources/boitiertube-update.ps1).Path
$before = $env:BOITIERTUBE_TEST_STARTUP_FAILURE
try {
    foreach ($mode in @('installed', 'portable')) {
        foreach ($failure in @($false, $true)) {
            $work = Join-Path $root "$mode-$failure"
            $session = Join-Path $work ('sessions/' + [guid]::NewGuid().ToString())
            $directory = 'versions/' + [guid]::NewGuid().ToString() + '/BoitierTube'
            $app = Join-Path $work $directory
            $base = Join-Path $work 'base'
            foreach ($dir in @($session, $app, $base)) { New-Item -ItemType Directory -Path $dir -Force | Out-Null }
            $launcher = if ($mode -eq 'installed') { 'Boitier Youtube Media.exe' } else { 'BoitierTube.exe' }
            Copy-Item $fixture (Join-Path $app $launcher)
            Copy-Item $fixture (Join-Path $base $launcher)
            $data = Join-Path $base 'data/profiles/sentinel'
            New-Item -ItemType Directory -Path $data -Force | Out-Null
            $sentinel = Join-Path $data 'private.txt'
            Set-Content -LiteralPath $sentinel -Value 'PRIVATE PROFILE MUST NOT CHANGE'
            $hash = (Get-FileHash -LiteralPath $sentinel).Hash
            $pointer = Join-Path $work 'active.json'
            $previousPointer = '{"version":"0.29.4","directory":"versions/00000000-0000-0000-0000-000000000000/BoitierTube"}'
            Set-Content -LiteralPath $pointer -Value $previousPointer
            $originalPointer = (Get-FileHash -LiteralPath $pointer).Hash
            $env:BOITIERTUBE_TEST_PREVIOUS_MARKER = Join-Path $work 'previous-started'
            $env:BOITIERTUBE_TEST_STARTUP_FAILURE = if ($failure) { '1' } else { '0' }
            $request = Join-Path $session 'request.json'
            @{pid=2147483647;base=$base;executable=(Join-Path $app $launcher);
              previous=(Join-Path $base $launcher);version='0.29.5';directory=$directory;
              portableRoot=$(if ($mode -eq 'portable') { $base } else { $null });timeoutSeconds=5
            } | ConvertTo-Json | Set-Content -LiteralPath $request
            $process = Start-Process powershell.exe -ArgumentList @('-NoProfile', '-NonInteractive', '-File', "`"$script`"", '-Request', "`"$request`"") -PassThru
            if (-not $process.WaitForExit(30000)) { throw 'Helper test timed out' }
            if ($failure) {
                if ($process.ExitCode -ne 1) { throw 'Failed startup was accepted' }
                if ((Get-FileHash -LiteralPath $pointer).Hash -ne $originalPointer) { throw 'Failed startup changed selected version' }
                for ($i = 0; $i -lt 50 -and -not (Test-Path -LiteralPath $env:BOITIERTUBE_TEST_PREVIOUS_MARKER); $i++) { Start-Sleep -Milliseconds 100 }
                if (-not (Test-Path -LiteralPath $env:BOITIERTUBE_TEST_PREVIOUS_MARKER)) { throw 'Previous executable not relaunched' }
            } else {
                if ($process.ExitCode -ne 0) { throw 'Successful startup was rejected' }
                if ((Get-Content -LiteralPath $pointer -Raw | ConvertFrom-Json).version -ne '0.29.5') { throw 'Version not activated' }
            }
            if ((Get-FileHash -LiteralPath $sentinel).Hash -ne $hash) { throw 'User profile changed' }
            if (-not (Test-Path -LiteralPath (Join-Path $base $launcher))) { throw 'Previous binary removed' }
            Write-Host "::notice::Update helper $mode failure=$failure PASS (profile and previous binary preserved)"
        }
    }
} finally {
    $env:BOITIERTUBE_TEST_STARTUP_FAILURE = $before
    $env:BOITIERTUBE_TEST_PREVIOUS_MARKER = $null
}
