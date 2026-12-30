# Servi une seule fois par l'app, sur 127.0.0.1. Relie Termux à l'app Le Plateau.
set -e
case "$PREFIX" in */com.termux/*) ;; *) echo "À lancer dans Termux."; exit 1 ;; esac
D="$HOME/.plateau"; umask 077; mkdir -p "$D" "$HOME/.termux"
printf '%s' '__URL__' > "$D/url"
printf 'Authorization: Bearer %s' '__JETON__' > "$D/entete"
curl -fsS -H "@$D/entete" -o "$D/run.sh" '__URL__/termux/run.sh'
curl -fsS -H "@$D/entete" -o "$PREFIX/bin/plateau" '__URL__/termux/plateau'
chmod 700 "$PREFIX/bin/plateau" "$D/run.sh"
P="$HOME/.termux/termux.properties"; touch "$P"
sed -i '/^[# ]*allow-external-apps/d' "$P"; echo 'allow-external-apps = true' >> "$P"
termux-reload-settings 2>/dev/null || true
curl -fsS -H "@$D/entete" --data-binary '{"appairage":"oui"}' '__URL__/diag' >/dev/null
echo; echo "✔ Termux est relié à l'app. Retourne dans Le Plateau."
