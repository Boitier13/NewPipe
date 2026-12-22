# Manual publication only. Never invoked by the normal CI; requires the operator's explicit consent.
param([Parameter(Mandatory=$true)][long]$RunId, [Parameter(Mandatory=$true)][string]$Confirmation)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
if ($Confirmation -cne 'PUBLIER BOITIERTUBE') { throw 'Publication non autorisée' }
$run = gh api "repos/Boitier13/NewPipe/actions/runs/$RunId" | ConvertFrom-Json
if ($LASTEXITCODE -ne 0 -or $run.conclusion -ne 'success' -or $run.name -ne 'CI') { throw 'CI verte obligatoire' }
$sha = (git rev-parse HEAD).Trim()
if ($LASTEXITCODE -ne 0 -or $sha -ne $run.head_sha) { throw 'Le checkout doit correspondre exactement au run validé' }
$config = Get-Content buildSrc/src/main/kotlin/ProjectConfig.kt -Raw
$version = [regex]::Match($config, 'NEWPIPE_VERSION_NAME = "([0-9]+\.[0-9]+\.[0-9]+)"').Groups[1].Value
if (-not $version) { throw 'Version absente' }
$work = Join-Path $env:TEMP ('boitiertube-release-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $work | Out-Null
gh run download $RunId --repo Boitier13/NewPipe --name boitiertube-windows-portable --dir "$work/portable"
if ($LASTEXITCODE -ne 0) { throw 'Portable non récupéré' }
gh run download $RunId --repo Boitier13/NewPipe --name boitiertube-windows --dir "$work/installers"
if ($LASTEXITCODE -ne 0) { throw 'Installateurs non récupérés' }
$zip = Join-Path $work 'portable/BoitierTube-windows-x64.zip'
python scripts/audit_distribution_privacy.py $zip
if ($LASTEXITCODE -ne 0) { throw 'Audit de confidentialité refusé' }
python scripts/prepare-update-manifest.py --version $version --archive $zip --output "$work/latest.json"
if ($LASTEXITCODE -ne 0) { throw 'Manifeste non généré' }
$tag = "v$version"
$releases = gh api 'repos/Boitier13/NewPipe/releases?per_page=100' | ConvertFrom-Json
if ($LASTEXITCODE -ne 0) { throw 'Impossible de vérifier les versions précédentes' }
foreach ($release in $releases) {
    if ($release.tag_name -match '^v([0-9]+\.[0-9]+\.[0-9]+)$' -and [version]$Matches[1] -ge [version]$version) {
        throw 'La version doit être strictement supérieure aux versions déjà livrées'
    }
}
# Draft first: clients cannot observe a public release missing latest.json.
gh release create $tag --repo Boitier13/NewPipe --target $sha --draft --title "BoitierTube $version" --notes "Version Windows validée par CI $RunId. Profils indépendants de NewPipe."
if ($LASTEXITCODE -ne 0) { throw 'Création du brouillon refusée (ne pas réutiliser une version existante)' }
$assets = @($zip, "$work/latest.json") + @(Get-ChildItem "$work/installers" -Recurse -File | Where-Object { $_.Extension -in @('.exe', '.msi') } | ForEach-Object { $_.FullName })
if ($assets.Count -lt 4) { throw 'MSI ou EXE manquant ; laisser le brouillon non publié' }
gh release upload $tag @assets --repo Boitier13/NewPipe
if ($LASTEXITCODE -ne 0) { throw 'Upload incomplet ; laisser le brouillon non publié' }
$release = gh release view $tag --repo Boitier13/NewPipe --json assets | ConvertFrom-Json
if ($LASTEXITCODE -ne 0 -or 'latest.json' -notin $release.assets.name -or 'BoitierTube-windows-x64.zip' -notin $release.assets.name) { throw 'Brouillon incomplet' }
gh release edit $tag --repo Boitier13/NewPipe --draft=false --latest
if ($LASTEXITCODE -ne 0) { throw 'Publication refusée' }
