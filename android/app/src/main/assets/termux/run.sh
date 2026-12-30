#!/bin/bash
# Lance UNE session du vrai Claude Code (binaire officiel, non modifié) dans Ubuntu.
# Les identifiants Claude restent dans Claude Code : ce script ne les lit pas.
set -u
D="${PLATEAU_DIR:-/root/.plateau}"
sid="${1:-}"
[[ "$sid" =~ ^[a-z0-9-]{4,64}$ ]] || { echo "session invalide" >&2; exit 2; }
BASE="$(cat "$D/url")"
H="@$D/entete"
export PATH="$HOME/.local/bin:/usr/local/bin:/usr/bin:/bin"

# Aucune facturation à part : on retire tout ce qui détournerait la connexion au forfait.
unset ANTHROPIC_API_KEY ANTHROPIC_AUTH_TOKEN ANTHROPIC_BASE_URL ANTHROPIC_PROFILE ANTHROPIC_MODEL
unset CLAUDE_CODE_USE_BEDROCK CLAUDE_CODE_USE_VERTEX CLAUDE_CODE_USE_FOUNDRY
if [ -n "${PLATEAU_ESSAI_API:-}" ]; then export ANTHROPIC_BASE_URL="$PLATEAU_ESSAI_API" ANTHROPIC_API_KEY=factice; fi

S="$D/s/$sid"
mkdir -p "$S/vide" && chmod 700 "$S"
trap 'rm -rf "$S"' EXIT
fini() { curl -sS -m 20 -H "$H" --data-binary "$1" "$BASE/session/$sid/fin" >/dev/null 2>&1; }
for f in mcp.json systeme.txt demande.txt reglage.txt; do
  curl -fsS -m 30 -H "$H" -o "$S/$f" "$BASE/session/$sid/$f" || { fini "echec-fichiers"; exit 3; }
done
chmod 600 "$S"/*.json "$S"/*.txt
{ read -r modele; read -r tours; read -r internes; read -r permis; } < "$S/reglage.txt"
# Liste fermée : jamais de modèle facturé hors forfait.
case "$modele" in sonnet|haiku|opus) ;; *) fini "modele-refuse"; exit 4 ;; esac
[[ "$tours" =~ ^[0-9]{1,3}$ ]] || { fini "reglage-invalide"; exit 4; }
case "$internes" in "-") internes="" ;; "WebSearch,WebFetch") ;; *) fini "outils-refuses"; exit 4 ;; esac

command -v claude >/dev/null || { fini "claude-absent"; exit 5; }
etat="$(claude auth status 2>/dev/null)"
methode="$(printf '%s' "$etat" | sed -n 's/.*"authMethod"[: ]*"\([^"]*\)".*/\1/p' | head -1)"
forfait="$(printf '%s' "$etat" | sed -n 's/.*"subscriptionType"[: ]*"\([^"]*\)".*/\1/p' | head -1)"
if [ -z "${PLATEAU_ESSAI_API:-}" ]; then
  case "$methode" in
    claude.ai|oauth_token) ;;
    none|"") fini "claude-deconnecte"; exit 6 ;;
    *) fini "connexion-payante"; exit 6 ;;
  esac
fi

export DISABLE_AUTOUPDATER=1 CLAUDE_CODE_DISABLE_AUTO_MEMORY=1 CLAUDE_CODE_DISABLE_CLAUDE_MDS=1
export CLAUDE_CODE_DISABLE_ARTIFACT=1 CLAUDE_CODE_DISABLE_1M_CONTEXT=1 ENABLE_TOOL_SEARCH=false
export MAX_MCP_OUTPUT_TOKENS=60000 MCP_TOOL_TIMEOUT=1500000
cd "$S/vide" || exit 7
{
  printf '{"type":"plateau_compte","methode":"%s","forfait":"%s"}\n' "$methode" "$forfait"
  claude -p --output-format stream-json --verbose \
    --model "$modele" --max-turns "$tours" \
    --system-prompt-file "$S/systeme.txt" \
    --mcp-config "$S/mcp.json" --strict-mcp-config \
    --tools "$internes" --allowedTools "$permis" \
    --permission-mode dontAsk --permission-prompts none \
    --setting-sources "" --disable-slash-commands --no-session-persistence \
    < "$S/demande.txt" 2> "$S/err.txt"
  echo $? > "$S/code"
} | curl -sS -N -H "$H" -H "Content-Type: application/x-ndjson" -H "Expect:" -X POST -T - "$BASE/session/$sid/flux" >/dev/null
code="$(cat "$S/code" 2>/dev/null || echo 99)"
fini "code-$code $(head -c 600 "$S/err.txt" 2>/dev/null | tr '\n"' '  ')"
