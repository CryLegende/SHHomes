<div align="center">

<img src="assets/logo.png" alt="SkyHand" width="140">

# SHHomes

*Homes sur l'île du joueur, avec un menu, des limites par groupe et des saisies par dialogue natif.*

<img src="https://img.shields.io/badge/Paper-26.4-f2a900?style=for-the-badge" alt="Paper 26.4"> <img src="https://img.shields.io/badge/Java-25-e76f00?style=for-the-badge" alt="Java 25"> <img src="https://img.shields.io/badge/SkyHand-Opale-3aa655?style=for-the-badge" alt="SkyHand Opale">

</div>

---

## Présentation

Homes sur l'île du joueur, avec un menu, des limites par groupe et des saisies par dialogue natif.

Un joueur place des homes sur son île avec `/sethome` et s'y téléporte avec `/home` : le menu des homes les liste et permet de les renommer, de changer leur ID, de les déplacer ou de les supprimer. Un home doit se trouver sur l'île de son propriétaire ; s'il n'y est plus au moment de partir, il est supprimé. Un clic dans le menu fait taper `/home <id>` au joueur : ce qui lui refuse la commande (combat, arène, mini-jeu) lui refuse aussi le clic. Le nombre de homes et le délai avant de revenir au même home dépendent du groupe du joueur (section `groups` de `config.yml`, permission `shhomes.group.<groupe>`). Les homes sont gardés dans un fichier JSON par joueur (`data/<uuid>.json`).

Utilisé sur : **Opale**.

Pendant l'attente entre deux voyages, le lit d'un home est voilé de blanc et se découvre jusqu'au moment où il resserve.

### Arrivée contrôlée

Avant de partir à un home (commande ou menu), les chunks d'arrivée sont chargés sans bloquer le serveur et la position est contrôlée. Le départ est refusé, avec sa raison, quand :

- des blocs pleins, ou presque (coffre, escalier), prennent la place du joueur ; une dalle, un tapis, un lit, une porte, une barrière, une échelle ou de l'eau laissent passer ;
- le joueur arriverait dans la lave, ou y tomberait ;
- il n'y a ni sol, ni eau, ni échelle à moins de `arrivee.sol-max` blocs sous le home. Un joueur qui a le droit de voler n'a pas besoin de sol, il arrive en vol.

Le refus porte un texte à cliquer, `[Venir quand même]`, qui lance `/home <id> forcer`. Le délai du home ne démarre qu'à l'arrivée : un refus, ou une téléportation annulée par un autre plugin (combat), ne le prend pas. La téléportation du staff au home d'un joueur (`/home view`) n'est pas contrôlée. `arrivee.controle: false` coupe le contrôle.

### Saisies par dialogue natif (clients 1.21.6 et plus)

Les saisies (nom, ID, confirmation de suppression) s'ouvrent dans une fenêtre Minecraft avec les boutons **Valider** et **Annuler** (Échap annule) :

- **Nom du home** (menu des paramètres) : champ de texte prérempli avec le nom actuel, les codes couleurs `&` restent acceptés.
- **ID du home** : champ de texte prérempli ; comme dans le chat, seul le premier mot est gardé, et l'ID ne doit pas déjà être pris.
- **Suppression** (`/delhome`, menu des paramètres, suppression d'un home par le staff avec `/home view`) : fenêtre de confirmation Oui / Non à la place du menu.

Les erreurs (nom vide ou trop long, ID déjà utilisé) s'affichent en rouge dans la fenêtre, qui se rouvre avec le texte déjà saisi. Les messages de succès, les droits (`shhomes.admin.delete` pour supprimer le home d'un autre) et les données JSON sont ceux de la saisie dans le chat.

Les clients plus anciens, ou `dialogues.actif: false`, utilisent la saisie dans le chat (mot `annuler`) et le menu de confirmation. Avec ViaVersion, le plugin lit la version du client (`dialogues.min-protocol`, 771 = 1.21.6) ; sans ViaVersion tous les clients reçoivent le dialogue.

Chaque fenêtre porte un jeton secret à usage unique, valable `dialogues.expiration` secondes : un clic ancien, rejoué, forgé ou venant d'un autre joueur est ignoré, et le home est revérifié au moment d'agir (toujours présent, bon propriétaire).

- **Rendu des fenêtres** : le titre est la première ligne du texte (la barre de titre ne garde que l'icône d'avertissement du client) et le joueur est aveuglé (effet Cécité) tant que la fenêtre est affichée, le texte se lit sur fond noir. L'effet est retiré dès que le joueur clique un bouton du dialogue, sinon dès qu'il tourne la caméra, se déplace ou ouvre un inventaire ; un joueur déjà aveugle pour une autre raison n'est pas touché. Option `aveugler-pendant-dialogues` (`true` par défaut).

## Dépendances

- Obligatoires : `SuperiorSkyblock2`
- Optionnelles : `ViaVersion`

## Commandes

| Commande | Alias | Description | Permission |
|---|---|---|---|
| `/home` | `/homes` | Ouvre le menu des homes. | `shhomes.home` |
| `/home <id>` | `/homes <id>` | Se téléporte au home d'ID donné. | `shhomes.home` |
| `/home <id> forcer` | `/homes <id> forcer` | S'y téléporte même si l'arrivée est refusée (lancée par le texte cliquable du refus). | `shhomes.home` |
| `/home view <joueur>` | `/homes view <joueur>` | Staff : menu des homes d'un joueur connecté. | `shhomes.admin.view` |
| `/sethome [id]` | — | Place un home à votre position. | `shhomes.sethome` |
| `/delhome <id>` | — | Supprime un home. | `shhomes.delhome` |
| `/shhomes reload` | — | Recharge `config.yml` et `messages.yml` ; un fichier invalide annule le rechargement ; les homes ne sont jamais touchés. | `shhomes.admin.reload` |
| `/shhomes list <joueur>` | — | Liste les homes d'un joueur, connecté ou non (pseudo exact), depuis la console aussi. | `shhomes.admin.list` |

`/shhomes` sans argument affiche une ligne d'usage qui ne liste que les sous-commandes permises à l'expéditeur.

## Permissions

| Permission | Description | Par défaut |
|---|---|---|
| `shhomes.*` | Toutes les permissions de SHHomes. | `op` |
| `shhomes.home` | Utiliser `/home`. | `op` |
| `shhomes.sethome` | Utiliser `/sethome`. | `op` |
| `shhomes.delhome` | Utiliser `/delhome`. | `op` |
| `shhomes.group.vip` | Limites du groupe « vip » (`groups.vip`) : nombre de homes et délai avant de revenir au même home. | `op` |
| `shhomes.group.vip+` | Limites du groupe « vip+ » (`groups.vip+`). | `op` |
| `shhomes.group.vipelite` | Limites du groupe « vipelite » (`groups.vipelite`). | `op` |
| `shhomes.admin` | Toutes les permissions d'administration (parent des suivantes). | `op` |
| `shhomes.admin.view` | `/home view <joueur>`, menu des homes d'un joueur connecté. | `false` |
| `shhomes.admin.tp` | Se téléporter au home d'un joueur depuis son menu. | `false` |
| `shhomes.admin.delete` | Supprimer le home d'un joueur depuis son menu. | `false` |
| `shhomes.admin.reload` | `/shhomes reload`, recharger `config.yml` et `messages.yml`. | `false` |
| `shhomes.admin.list` | `/shhomes list <joueur>`, liste des homes d'un joueur. | `false` |

Un nœud `shhomes.group.<clé>` existe pour chaque clé de `groups` : les trois ci-dessus correspondent aux groupes du fichier par défaut.

## Configuration

Fichiers par défaut, avec des valeurs d'exemple. Cliquez sur un fichier pour l'ouvrir :

<pre>
plugins/SHHomes/
├── <a href="src/main/resources/messages.yml">messages.yml</a>   messages et sous-section admin
└── <a href="src/main/resources/config.yml">config.yml</a>
    ├── settings, groups, menus
    ├── <a href="src/main/resources/config.yml#L59">arrivee</a>                   contrôle de l'arrivée (controle, sol-max)
    ├── <a href="src/main/resources/config.yml#L91">dialogues</a>
    │   ├── <a href="src/main/resources/config.yml#L92">actif</a>                 dialogues activés (false : saisie dans le chat)
    │   ├── <a href="src/main/resources/config.yml#L95">min-protocol</a>          version de protocole minimale (771 = 1.21.6)
    │   ├── <a href="src/main/resources/config.yml#L97">expiration</a>            validité d'une fenêtre, en secondes
    │   ├── <a href="src/main/resources/config.yml#L98">boutons</a>               textes Valider / Annuler
    │   ├── <a href="src/main/resources/config.yml#L101">nom</a>                   fenêtre du nom (titre, corps, champ, longueur-max)
    │   ├── <a href="src/main/resources/config.yml#L109">id</a>                    fenêtre de l'ID
    │   ├── <a href="src/main/resources/config.yml#L116">suppression</a>           confirmation de suppression (corps, corps-admin, oui, non)
    │   ├── <a href="src/main/resources/config.yml#L129">erreurs</a>               erreurs affichées en rouge dans la fenêtre
    │   └── <a href="src/main/resources/config.yml#L137">messages</a>              fenêtre expirée, erreur inattendue
</pre>

Au démarrage et à `/shhomes reload`, les options nouvelles du jar sont ajoutées seules à ces deux fichiers, avec leurs commentaires ; une ligne déjà présente n'est jamais changée. Les groupes (`groups`) sont ceux du serveur : ceux du jar n'y sont pas ajoutés.

## Compilation

Java 25 et Maven :

```bash
mvn clean package
```

Le pom parent et les classes communes viennent de [SHSocle](https://github.com/CryLegende/SHSocle) : `mvn install` dans son dossier avant la première compilation.

Le jar est généré dans `target/`.

---

<div align="center">

<sub>Développé par <b>Cry_Legende</b> pour le serveur <b>SkyHand</b> · Tous droits réservés</sub>

</div>
