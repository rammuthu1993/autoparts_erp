$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$ai = Join-Path $root "src/main/java/com/autoparts/erp/ai"
$tests = Join-Path $root "src/test/java/com/autoparts/erp/ai"
$forbidden = @("langgraph4j","langgraph","CompiledGraph","ErpAiGraph","ErpAiAgentService","LangChain4j")
$files = @()
if (Test-Path $ai) { $files += Get-ChildItem $ai -Recurse -Filter *.java }
if (Test-Path $tests) { $files += Get-ChildItem $tests -Recurse -Filter *.java }
foreach ($file in $files) {
  $content = Get-Content $file.FullName -Raw
  foreach ($term in $forbidden) {
    if ($content -match [regex]::Escape($term)) { throw "Forbidden legacy reference '$term' in $($file.FullName)" }
  }
}
Write-Host "AI package scan passed: no legacy graph framework references."
