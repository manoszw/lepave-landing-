#!/usr/bin/env bash
# Optimisation d'une TV TCL Google TV (65C845, 55T69C) via ADB.
# Tout est réversible : les applis sont désactivées (pas supprimées).
#
# Usage :
#   ./optimize-tcl-tv.sh <IP_DE_LA_TV> scan       # liste les applis installées
#   ./optimize-tcl-tv.sh <IP_DE_LA_TV> optimize   # coupe les applis inutiles, accélère les animations
#   ./optimize-tcl-tv.sh <IP_DE_LA_TV> salon      # installe le menu « Chambre » sur la touche Accueil
#   ./optimize-tcl-tv.sh <IP_DE_LA_TV> restore    # annule tout
set -euo pipefail
cd "$(dirname "$0")"

IP="${1:-}"
MODE="${2:-}"
if [[ -z "$IP" || ! "$MODE" =~ ^(scan|optimize|salon|restore)$ ]]; then
  sed -n '5,9p' "$0"; exit 1
fi
command -v adb >/dev/null || { echo "adb introuvable : installe 'android-platform-tools'."; exit 1; }

# Applis inutiles pour regarder Stremio, YouTube, YouTube Music et la PS5.
# Celles qui n'existent pas sur ta TV sont simplement ignorées.
BLOAT=(
  # TCL
  com.tcl.waterfall.overseas        # TCL Channel (contenu sponsorisé)
  com.tcl.channelplus               # TCL Channel+ (chaînes sponsorisées)
  com.tcl.messagebox                # Messages promotionnels TCL
  com.tcl.usercenter                # Compte TCL
  com.tcl.common.weather            # Météo TCL
  com.tcl.tvhealthcheck             # Diagnostic TCL en tâche de fond
  com.tcl.MultiScreenInteraction_TV # T-Cast
  com.tcl.gallery                   # Galerie TCL
  com.tcl.ui_mediaCenter            # Lecteur média TCL
  com.tcl.exhibit                   # Mode démo magasin
  com.tcl.esticker                  # Autocollants pub du mode magasin
  com.tcl.logkit                    # Collecte de journaux
  com.tcl.smartalexa                # Alexa
  com.tcl.ocean.instructions        # Mode d'emploi intégré
  com.tcl.repairguide               # Guide de réparation
  com.tcl.browser                   # Navigateur TCL
  # Google
  com.google.android.katniss        # Assistant Google / Gemini (voix + bouton micro)
  com.google.android.videos         # Google TV (films à louer)
  com.google.android.play.games     # Play Jeux
  com.google.android.youtube.tvkids # YouTube Kids
  com.google.android.youtube.tvunplugged # YouTube TV
  com.google.android.tvrecommendations
  com.google.android.feedback       # Envoi de rapports Google
  com.google.android.marvin.talkback
  com.android.printspooler
  # Applis préinstallées non utilisées
  com.netflix.ninja                 # Netflix
  com.netflix.tokenmanager          # Netflix (service de fond)
  com.amazon.amazonvideo.livingroom # Prime Video
  com.disney.disneyplus             # Disney+
  com.spotify.tv.android            # Spotify
  com.facebook.katana
  com.canal.android.canal           # Canal+
  com.orange.owtv.tv                # TV d'Orange
  fr.francetv.pluzz                 # france.tv
  fr.m6.m6replay                    # M6+
  fr.tf1.mytf1                      # TF1+
  tv.arte.plus7                     # ARTE
)

# Accueil Google TV et son accueil de secours (désactivés par les anciennes versions du script).
STOCK_LAUNCHER=(
  com.google.android.apps.tv.launcherx
  com.google.android.tungsten.setupwraith
)
SALON=fr.mano.salon
SALON_KEYS="$SALON/$SALON.KeyService"

adb connect "$IP:5555" >/dev/null
echo "Connecté à $IP — si la TV affiche « Autoriser le débogage ? », accepte."
adb -s "$IP:5555" wait-for-device
A=(adb -s "$IP:5555" shell)
installed() { "${A[@]}" pm list packages | sed 's/package://' | tr -d '\r'; }

case "$MODE" in
  scan)
    echo "== Applis Google, TCL et installées =="
    installed | grep -Ei '^com\.(google|tcl)|netflix|amazon|disney|spotify|stremio' | sort || true
    "${A[@]}" pm list packages -3 | sed 's/package://' | tr -d '\r' | sort
    echo; echo "== Déjà désactivées =="
    "${A[@]}" pm list packages -d | sed 's/package://' | tr -d '\r' | sort
    echo; echo "== Mémoire =="
    "${A[@]}" cat /proc/meminfo | head -3
    ;;

  optimize)
    echo "-> Animations accélérées (0.5x) : l'interface paraît beaucoup plus réactive"
    for k in window_animation_scale transition_animation_scale animator_duration_scale; do
      "${A[@]}" settings put global "$k" 0.5
    done

    echo "-> Désactivation des applis inutiles"
    list="$(installed)"
    for p in "${BLOAT[@]}"; do
      if grep -qx "$p" <<<"$list"; then
        "${A[@]}" pm disable-user --user 0 "$p" >/dev/null && echo "   désactivé : $p"
      fi
    done

    echo "-> Nettoyage des caches et arrêt des processus en arrière-plan"
    "${A[@]}" pm trim-caches 999G >/dev/null || true
    "${A[@]}" am kill-all

    echo "Terminé. Redémarre la TV (débranche 30 s) pour un effet maximal."
    ;;

  salon)
    echo "-> Installation du menu Chambre"
    adb -s "$IP:5555" install -r salon.apk >/dev/null
    echo "-> Accueil Google TV gardé pour le bouton ⚙️ (panneau image et mode jeu)"
    for p in "${STOCK_LAUNCHER[@]}"; do
      "${A[@]}" pm enable "$p" >/dev/null 2>&1 || true
    done
    echo "-> Touche Accueil de la télécommande → menu Chambre"
    # Retirer puis remettre le service : Android le relance après la mise à jour de l'appli.
    current="$("${A[@]}" settings get secure enabled_accessibility_services | tr -d '\r')"
    others="$(tr ':' '\n' <<<"$current" | grep -vx -e "$SALON_KEYS" -e null -e '' | paste -sd: - || true)"
    if [[ -n "$others" ]]; then
      "${A[@]}" settings put secure enabled_accessibility_services "$others"
      "${A[@]}" settings put secure enabled_accessibility_services "$others:$SALON_KEYS"
    else
      "${A[@]}" settings delete secure enabled_accessibility_services >/dev/null
      "${A[@]}" settings put secure enabled_accessibility_services "$SALON_KEYS"
    fi
    "${A[@]}" settings put secure accessibility_enabled 1
    "${A[@]}" cmd package set-home-activity "$SALON/.HomeActivity" >/dev/null 2>&1 || true
    "${A[@]}" input keyevent KEYCODE_HOME
    echo "Terminé. Si la TV demande quel accueil utiliser, choisis Chambre puis « Toujours »."
    ;;

  restore)
    for k in window_animation_scale transition_animation_scale animator_duration_scale; do
      "${A[@]}" settings put global "$k" 1.0
    done
    for p in "${BLOAT[@]}" "${STOCK_LAUNCHER[@]}"; do
      "${A[@]}" pm enable "$p" >/dev/null 2>&1 && echo "   réactivé : $p" || true
    done
    current="$("${A[@]}" settings get secure enabled_accessibility_services | tr -d '\r')"
    if [[ "$current" == *"$SALON_KEYS"* ]]; then
      new="$(tr ':' '\n' <<<"$current" | grep -vx "$SALON_KEYS" | paste -sd: - || true)"
      if [[ -n "$new" ]]; then
        "${A[@]}" settings put secure enabled_accessibility_services "$new"
      else
        "${A[@]}" settings delete secure enabled_accessibility_services >/dev/null
      fi
    fi
    adb -s "$IP:5555" uninstall "$SALON" >/dev/null 2>&1 && echo "   désinstallé : menu Salon" || true
    "${A[@]}" input keyevent KEYCODE_HOME
    echo "Réglages d'origine restaurés."
    ;;
esac
