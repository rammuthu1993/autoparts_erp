$ErrorActionPreference = 'Stop'
$patterns = @('org\.bsc\.langgraph4j', 'langgraph4j', 'CompiledGraph', 'RunnableConfig', 'AgentState')
$roots = @('src/main/java', 'src/test/java')
$hits = @()
foreach ($root in $roots) {
    if (Test-Path $root) {
        $hits += Get-ChildItem $root -Recurse -File -Include *.java | Select-String -Pattern $patterns
    }
}
$pomHits = Select-String -Path 'pom.xml' -Pattern $patterns -ErrorAction SilentlyContinue
if ($hits.Count -gt 0 -or $pomHits) {
    $hits | ForEach-Object { Write-Host $_.Path ':' $_.LineNumber ':' $_.Line }
    $pomHits | ForEach-Object { Write-Host $_.Path ':' $_.LineNumber ':' $_.Line }
    throw 'Legacy graph references remain.'
}
Write-Host 'PASS: no LangGraph4j dependency or graph source references found.'
