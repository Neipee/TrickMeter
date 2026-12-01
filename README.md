# TrickMeter

TrickMeter mesure les rotations d’un téléphone Android. L’application affiche l’axe dominant, les tours signés, le nombre de tours complets estimés et un multiplicateur égal à ce nombre. Le traitement se fait sur l’appareil, sans compte ni autorisation réseau.

[Télécharger l’APK signé v1.0.1](https://github.com/Neipee/TrickMeter/releases/download/v1.0.1/TrickMeter-v1.0.1.apk) · Android 6.0 (API 23) ou ultérieur.

## Utilisation

1. Sélectionnez **Tenu** ou **Lancer**, puis **Calibrer et démarrer**. Gardez le téléphone immobile jusqu’à la fin de la calibration.
2. En mode **Tenu**, effectuez la rotation avec le téléphone en main. La mesure se termine après un retour au calme. Vous pouvez aussi toucher **Terminer la mesure**.
3. En mode **Lancer** expérimental, attendez que l’app affiche **Lancer armé**. La mesure démarre au début du vol détecté et se termine à la reprise d’appui. Ce mode requiert un gyroscope et un accéléromètre. Le mode Tenu requiert seulement le gyroscope.

Les axes sont ceux du capteur Android. Sur un téléphone dont l’orientation naturelle est le portrait, X traverse la largeur, Y suit la longueur et Z pointe hors de l’écran. Un tour autour de Y donne **Kickflip possible**, autour de X **Salto possible** et autour de Z **Spin possible**. Ces noms sont des analogies fondées sur le mouvement du téléphone. Le signe indique le sens selon la convention des axes Android. [Référence Android sur les axes et horodatages](https://developer.android.com/reference/android/hardware/SensorEvent)

Le compte utilise une tolérance de 8° autour d’un tour complet. Une rotation partielle peut donner zéro tour complet. Si plusieurs axes se partagent la rotation, si le sens s’inverse nettement ou si le signal est incomplet, l’application signale l’incertitude et masque les compteurs. Une rotation très rapide ou excentrée peut saturer le gyroscope ou perturber le signal de chute libre. Les seuils ont été validés sur des traces synthétiques et restent à confirmer sur des téléphones physiques.

## Compiler et tester

Le projet utilise l’API native Android et se compile sans Gradle ni dépendance applicative externe. Prérequis : Python 3.9 ou ultérieur, JDK 17 ou ultérieur et, pour l’APK, les paquets Android SDK `platforms;android-36` et `build-tools;36.0.0`. Définissez `JAVA_HOME` et `ANDROID_HOME` si nécessaire.

```sh
python build.py --tests-only
python build.py
```

Le second appel exécute les tests et écrit l’APK dans `dist/`. Vous pouvez l’installer avec `adb install -r dist/TrickMeter-v1.0.1.apk`. Par défaut, le script signe l’APK avec une clé de développement propre à la machine. Pour signer avec votre propre magasin PKCS#12, renseignez le mot de passe dans la variable d’environnement `TRICKMETER_KEY_PASSWORD`, puis exécutez `python build.py --keystore chemin/vers/cle.p12`. L’alias par défaut est `trickmeter`. Il peut être changé avec `--alias`. Les mises à jour d’une installation doivent conserver la même clé de signature.

Les traces couvrent un et deux tours, les trois axes, les deux signes, le bruit, l’immobilité, la rotation partielle, les axes mixtes, l’inversion de sens, les mesures manquantes ou saturées, la calibration et les bornes temporelles des modes Tenu et Lancer.
