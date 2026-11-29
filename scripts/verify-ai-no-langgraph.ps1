$ErrorActionPreference = "Stop"

$patterns = @(
    "org\.bsc\.langgraph4j",
    "org\.bsc\.async",
    "\bCompiledGraph\b",
    "\bStateGraph\b",
    "\bGraphInput\b",
    "\bNodeOutput\b",
    "\bRunnableConfig\b",
    "\bAsyncGenerator\b",
    "ErpAiGraphNodes",
    "ErpAiGraphState",
    "ErpAiGraphWorkflow",
    "ErpAiAgentService"
)

$roots = @("src/main/java", "src/test/java")
$files = Get-ChildItem $roots -Recurse -File -Include *.java
$matches = $files | Select-String -Pattern $patterns

if ($matches) {
    $matches | Format-Table Path, LineNumber, Line -AutoSize
    throw "Legacy graph references remain in Java source."
}

$pom = Get-Content "pom.xml" -Raw
if ($pom -match "langgraph4j|org\.bsc") {
    throw "Legacy graph dependency remains in pom.xml."
}

Write-Host "PASS: no LangGraph4j dependency or Java source references found."
