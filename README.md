<img src="docs/logo/smartcampus-logo.png" alt="SmartCampus" width="320">

# SmartCampus

> **Système intelligent de gestion des salles et des réservations universitaires.**
> Projet logiciel et fil rouge DevOps mené dans un cadre universitaire (ENSA Khouribga — Université Sultan Moulay Slimane).

---

## 📌 Présentation du Projet

**SmartCampus** est une solution conçue pour optimiser et simplifier la gestion des ressources physiques (amphithéâtres, salles de cours, laboratoires) au sein d'un établissement universitaire.

L'application vise à fluidifier les flux de réservation pour les cours magistraux, travaux dirigés, soutenances et événements associatifs, en éliminant les conflits d'horaires et en apportant des services d'assistance intelligents aux étudiants, enseignants et administrateurs.

---

## 🚀 État d'Avancement des Fonctionnalités

Afin de garantir une traçabilité rigoureuse entre la conception UML et le code source, les fonctionnalités sont catégorisées selon leur état réel d'implémentation :

### ✅ 1. Fonctionnalités Implémentées et Fonctionnelles
- **API d'Authentification Sécurisée (`/api/login`)** :
  - Connexion via identifiants institutionnels (e-mail & mot de passe).
  - Hachage et salage cryptographique des mots de passe (PBKDF2WithHmacSHA256 avec sel aléatoire).
  - Délivrance d'un jeton de session sécurisé (Bearer Token).
  - Politique de protection anti-brute force : verrouillage temporaire du compte pendant **15 minutes** après **3 échecs consécutifs** (HTTP `423 Locked`).
- **Consultation du Profil Connecté (`/api/me`)** :
  - Extraction de l'identité de l'utilisateur à partir du jeton transmis dans l'en-tête `Authorization: Bearer <token>`.
- **Déconnexion Sécurisée (`/api/logout`)** :
  - Révocation et invalidation immédiate de la session active côté serveur.
- **Surveillance & Disponibilité (`/api/health`)** :
  - Endpoint de healthcheck pour les orchestrateurs et sondes Docker.
- **Persistance Relationnelle & Initialisation** :
  - Persistance des utilisateurs sous **PostgreSQL 17** via **Spring Data JPA** (`UserEntity`, `SpringDataUserRepository`, `JpaUserRepositoryAdapter`).
  - Création du premier compte administrateur et de l'inventaire des salles au premier démarrage (`InitialisationCampus`).
- **Tests d'Intégration & Unitaires** :
  - Suite de tests automatisés validant les scénarios d'authentification et de sécurité via **MockMvc** et **JUnit 5**.

### 🔄 2. Fonctionnalités En Cours de Développement
- **Gestion des Utilisateurs & Rôles** :
  - Finalisation des entités et des endpoints de gestion différenciée selon les rôles : `STUDENT`, `PROFESSOR`, `ADMIN`.
  - Attribution des privilèges et activation/désactivation administrative des comptes.

### 📋 3. Fonctionnalités Prévues (Roadmap UML)
- **Catalogue & Consultation des Salles** :
  - Inventaire des salles par département, type (cours, TD, TP, amphithéâtre), capacité et équipements disponibles (projecteur, visioconférence, etc.).
- **Moteur de Réservation Intelligent** :
  - Réservation de créneaux pour cours ou événements universitaires.
  - Vérification automatisée et temps réel de la disponibilité (détection préventive des chevauchements de plannings).
  - Gestion du cycle de vie des réservations (Demande ➔ En attente ➔ Validée / Refusée ➔ Annulée).
- **Validation Administrative** :
  - Interface et workflow d'approbation ou de refus des demandes par les administrateurs et responsables de département.
- **Module d'Annulation** :
  - Annulation de réservation avec libération instantanée du créneau pour la communauté.
- **Notifications Intelligentes** :
  - Alertes automatisées par e-mail / in-app (confirmations, rappels de cours, modifications de salle ou annulations d'urgence).
- **Chatbot Intelligent d'Assistance Campus** :
  - Backend FastAPI/Gemini, passerelle Spring Boot authentifiée, interface web flottante et accès en temps réel aux données SmartCampus (cours, salles, équipements, réservations, emploi du temps) implémentés (voir section Chatbot IA). L'enrichissement avec une base vectorielle/RAG reste à faire.
- **Tableau de Bord Décisionnel & Statistiques** :
  - Métriques d'occupation des espaces, taux d'utilisation par département et indicateurs d'aide à la décision.

---

## 🛠️ Stack Technique

| Domaine | Technologies |
| :--- | :--- |
| **Langage** | **Java 21** (LTS) |
| **Framework Backend** | **Spring Boot 3.5.7** (`spring-boot-starter-web`, `spring-boot-starter-data-jpa`) |
| **Base de Données** | **PostgreSQL 17** (Conteneurisé via Docker) |
| **Service IA** | **FastAPI (Python)** + **Gemini API** |
| **ORM & Persistance** | **Spring Data JPA / Hibernate** |
| **Conteneurisation** | **Docker & Docker Compose** |
| **Tests** | **JUnit 5, MockMvc, Spring Boot Test** |
| **Build & Dépendances** | **Apache Maven** |
| **Intégration Continue (CI)** | **Jenkins** (`Jenkinsfile` déclaratif) |

---

## 📁 Structure du Projet

```text
smartcampus/
├── ai-service/                 # Microservice IA FastAPI (chatbot Gemini, historique en mémoire)
├── Dockerfile                  # Image de l'application (build Maven + JRE 21)
├── docker-compose.yml          # PostgreSQL 17 + Mailpit + service IA interne + application
├── Jenkinsfile                 # Pipeline CI/CD (Checkout, Build, Test, Archive)
├── pom.xml                     # Dépendances Maven (Spring Boot, JPA, Postgres)
├── README.md                   # Documentation du projet
└── src/
    ├── main/
    │   ├── java/com/smartcampus/
    │   │   ├── SmartCampusApplication.java   # Point d'entrée Spring Boot
    │   │   ├── ApiServer.java                # Ancien serveur HTTP
    │   │   ├── App.java                      # Ancien point d'entrée
    │   │   ├── auth/                         # Domaine Authentification & Métier
    │   │   │   ├── LoginResult.java          # Modèle de résultat d'authentification
    │   │   │   ├── LoginService.java         # Logique métier (tentatives, verrouillage, sessions)
    │   │   │   ├── PasswordHasher.java       # Hachage PBKDF2WithHmacSHA256 avec salage sécurisé
    │   │   │   ├── User.java                 # Modèle domaine utilisateur
    │   │   │   ├── UserRepository.java       # Interface repository domaine
    │   │   │   └── InMemoryUserRepository.java
    │   │   ├── config/
    │   │   │   └── AuthConfig.java           # Déclaration des Beans Spring
    │   │   ├── controller/                   # Couche Contrôleurs REST
    │   │   │   ├── AuthController.java       # Endpoints /api/login, /api/me, /api/logout
    │   │   │   └── HealthController.java     # Endpoint /api/health
    │   │   └── persistence/                  # Implémentation JPA / Base de données
    │   │       ├── JpaUserRepositoryAdapter.java # Adaptateur repository domaine -> JPA
    │   │       ├── SpringDataUserRepository.java # Interface Spring Data JPA
    │   │       └── UserEntity.java           # Entité JPA associée à la table "users"
    │   └── resources/
    │       └── application.properties        # Configuration applicative (ports, datasource)
    └── test/java/com/smartcampus/            # Tests unitaires et d'intégration
        ├── ApiServerTest.java                # Tests de l'ancien serveur HTTP
        ├── auth/
        │   ├── LoginServiceTest.java
        │   └── PasswordHasherTest.java
        └── controller/
            └── AuthControllerTest.java       # Tests MockMvc des endpoints REST
```

---

## ⚙️ Configuration & Ports

Les paramètres de l'application sont centralisés dans `src/main/resources/application.properties` et `docker-compose.yml` :

| Composant | Hôte / URL | Port Hôte | Port Interne | Identifiants par défaut |
| :--- | :--- | :--- | :--- | :--- |
| **Serveur Spring Boot** | `http://localhost` | **`8081`** | `8081` | — |
| **PostgreSQL** | `localhost` | **`5433`** | `5432` | Base: `smartcampus`<br>User: `smartcampus`<br>Pass: `smartcampus_dev` |

### Premier démarrage
Sur une base vide, l'application crée seulement :
- le compte administrateur `admin@smartcampus.ma` (variable `SC_ADMIN_EMAIL`). Son mot de passe vient de `SC_ADMIN_PASSWORD` ; s'il n'est pas fourni, il est généré et affiché une seule fois dans les logs (`docker compose logs app`) ;
- les 4 départements et les 16 salles de la conception (désactivable avec `SC_INVENTAIRE_SALLES=false`), modifiables dans Administration.

Les comptes des professeurs et des étudiants sont créés par l'administrateur (Administration → Utilisateurs). Il n'y a aucune réservation fictive : le tableau de bord se remplit avec l'usage.

### E-mails (mot de passe oublié)
**Par défaut : Mailpit**, un faux serveur SMTP local et gratuit, lancé avec `docker compose up`. Aucun e-mail ne sort du PC : tous les messages se lisent sur `http://localhost:8025`. Avec l'application lancée hors Docker : `docker compose up -d mailpit`.

**Envoyer de vrais e-mails avec Gmail** (sans nom de domaine) : activer la validation en deux étapes du compte Google, créer un « mot de passe d'application », puis créer un fichier `.env` à la racine (ignoré par Git, à ne jamais partager) :
```
SC_SMTP_HOST=smtp.gmail.com
SC_SMTP_PORT=587
SC_SMTP_USER=adresse@gmail.com
SC_SMTP_PASSWORD=mot-de-passe-d-application
SC_SMTP_AUTH=true
SC_SMTP_TLS=true
SC_MAIL_FROM=adresse@gmail.com
```
Puis `docker compose up -d`. Le compte SmartCampus testé doit avoir une vraie adresse e-mail. Pour ouvrir le lien depuis un autre appareil du même réseau, ajouter `SC_BASE_URL=http://<adresse IP du PC>:8081`.

### Lancer sans Docker (base H2 en mémoire)
```bash
mvn clean package
java -jar target/smartcampus-1.0.jar --spring.profiles.active=h2
```
Puis ouvrir `http://localhost:8081`. La base est vidée à chaque démarrage.

---

## 🖥️ Interface web

Pages servies par Spring Boot (`src/main/resources/static`, HTML/CSS/JS sans étape de build) :

| Page | Rôles | Contenu |
| :--- | :--- | :--- |
| `index.html` | tous | Connexion |
| `salles.html` | tous | Salles libres sur un créneau, réservation (professeur), demande (étudiant), « me prévenir si elle se libère » |
| `reservations.html` | étudiant, professeur | Réservations à venir et passées, annulation, changement de salle, alertes |
| `emploi-du-temps.html` | tous | Semaine en grille ; étudiant = cours de son groupe ; prochain cours |
| `admin.html` | administrateur | Demandes à valider/refuser, toutes les réservations, salles et départements, comptes |
| `tableau-de-bord.html` | administrateur | Indicateurs d'occupation, carte de chaleur, export CSV |

La cloche de l'en-tête affiche les notifications et les reçoit en temps réel (WebSocket STOMP sur `/ws`, jeton envoyé à la connexion, file privée `/user/queue/notifications`).

## 📡 API ajoutée (SC-20)

Toutes ces routes, sauf celles marquées « public », exigent `Authorization: Bearer <jeton>`. L'utilisateur est toujours lu depuis le jeton. Erreurs : `{"error": "message en français"}`.

| Méthode | Route | Rôle | Description |
| :--- | :--- | :--- | :--- |
| POST | `/api/mot-de-passe/oubli` | public | `{"email"}` : envoie un lien valable 30 min. Même réponse (204) que le compte existe ou non |
| POST | `/api/mot-de-passe/reinitialisation` | public | `{"jeton", "nouveau"}` : usage unique, ferme toutes les sessions |
| POST | `/api/mot-de-passe/changement` | tous | `{"actuel", "nouveau"}` : ferme les autres sessions |
| GET | `/api/me` | tous | Identité, rôle et groupe de l'utilisateur connecté |
| GET | `/api/salles?debut=&fin=&type=&departementId=&capaciteMin=` | tous | Salles filtrées ; `disponible` si un créneau est donné |
| GET | `/api/salles/{id}/occupation?jour=` | tous | Créneaux réservés d'une salle sur un jour |
| GET | `/api/salles/occupations?jour=` | tous | La même chose pour toutes les salles, en un appel |
| POST / PUT | `/api/salles`, `/api/salles/{id}` | admin | Créer / modifier une salle (RG10 : un amphi n'a pas de département) |
| GET / POST / PUT | `/api/departements`, `/api/departements/{id}` | admin pour écrire | Départements |
| POST | `/api/reservations` | étudiant, professeur | Étudiant : EVENEMENT, EN_ATTENTE. Professeur : COURS (avec groupe) ou EVENEMENT, CONFIRMEE |
| GET | `/api/reservations/mes` | tous | Mes réservations |
| GET | `/api/reservations/en-attente` | admin | Demandes à traiter |
| GET | `/api/reservations?du=&au=&statut=` | admin | Toutes les réservations d'une période |
| POST | `/api/reservations/{id}/validation` | admin | Valide (revérifie que la salle est libre) |
| POST | `/api/reservations/{id}/refus` | admin | Refuse, `{"raison": "..."}` obligatoire |
| POST | `/api/reservations/{id}/annulation` | demandeur ou admin | Annule ; raison obligatoire pour l'admin |
| POST | `/api/reservations/{id}/changement-salle` | demandeur ou admin | `{"salleId": n}` vers une salle libre |
| GET | `/api/emploi-du-temps?semaine=AAAA-MM-JJ` | tous | Créneaux de la semaine |
| GET | `/api/emploi-du-temps/prochain-cours` | étudiant, professeur | Cours en cours ou prochain cours (utile au chatbot, CB-01) |
| POST / GET / DELETE | `/api/salles/{id}/alertes`, `/api/alertes/mes`, `/api/alertes/{id}` | étudiant, professeur | Alertes « salle libérée » |
| GET / POST | `/api/notifications/me`, `/api/notifications/{id}/lu`, `/api/notifications/me/tout-lu` | tous | Notifications de l'utilisateur |
| GET | `/api/dashboard?du=&au=&departementId=&type=` , `/api/dashboard/export.csv` | admin | Indicateurs d'occupation, export CSV |
| GET / POST / PATCH | `/api/utilisateurs`, `/api/utilisateurs/{id}/actif` | admin | Comptes : liste, création, activation |

Règles de gestion appliquées côté serveur : RG2 à RG10 de `conception/README.md`. Deux réservations simultanées sur la même salle
sont sérialisées par un verrou sur la ligne de la salle (`SELECT ... FOR UPDATE`), donc il ne peut pas y avoir de double réservation.

Notifications produites : confirmation, refus (avec raison), annulation (au demandeur et aux étudiants du groupe pour un cours),
changement de salle, rappel 30 min avant (`smartcampus.reminder.minutes-before`), salle libérée, nouvelle demande (aux administrateurs).

---

## 🤖 Chatbot IA (service FastAPI + passerelle Spring)

Le chatbot repose sur deux composants :

- **`ai-service/`** : microservice FastAPI qui appelle Gemini et conserve l'historique des conversations en mémoire.
  - `GET /health`
  - `POST /api/v1/chat`
  - `POST /api/v1/conversations`, `GET /api/v1/conversations/{id}`, `DELETE /api/v1/conversations/{id}`
- **Passerelle Spring Boot** : seule entrée accessible au frontend, protégée par le jeton Bearer existant (`/api/**`).
  - `POST /api/chat` : envoie `{"message": "...", "conversation_id": "<UUID optionnel>"}` au service IA.
  - `POST /api/conversations`, `GET /api/conversations/{id}`, `DELETE /api/conversations/{id}` : gestion de l'historique.
  - La propriété d'une conversation est contrôlée côté Spring Boot : un utilisateur ne peut pas lire, continuer ou supprimer la conversation d'un autre utilisateur.

Configuration et démarrage :

- En local, suivre `ai-service/README.md` (environnement virtuel Python, `.env` local avec `AI_SERVICE_GEMINI_API_KEY`, port `8000`).
- Avec Docker Compose, renseigner `AI_SERVICE_GEMINI_API_KEY` dans l'environnement ou dans un fichier `.env` à la racine (jamais commité). Le service `ai-service` reste interne au réseau Compose (`expose: 8000`, aucun port publié sur l'hôte) et seul Spring Boot (`8081`) expose les routes `/api/chat` et `/api/conversations`.
- Délais recommandés : timeout fournisseur `AI_SERVICE_LLM_TIMEOUT_SECONDS=60`, timeout de lecture Spring `SC_AI_READ_TIMEOUT_MS=70000`, timeout de connexion `SC_AI_CONNECT_TIMEOUT_MS=3000`. Le timeout de lecture Spring doit rester supérieur au timeout du fournisseur.
- Les tests du service IA utilisent des faux clients et ne font aucun appel réseau réel : `.venv/bin/pytest` depuis `ai-service/`. Côté Spring, les tests du gateway mockent le client IA.

Limites actuelles : l'historique et la propriété des conversations sont conservés en mémoire (perdus au redémarrage) ; l'accès aux données du campus est déterministe et limité aux intentions prises en charge, sans base vectorielle/RAG.

---

## 📦 Installation & Démarrage

### 1. Prérequis
Assurez-vous d'avoir installé sur votre machine :
- **JDK 21** ou supérieur
- **Apache Maven 3.9+**
- **Docker** et **Docker Compose**

---

### 2. Démarrage avec Docker Compose

**Tout lancer (PostgreSQL + Mailpit + service IA + application)** à la racine du projet, après avoir fourni `AI_SERVICE_GEMINI_API_KEY` (environnement ou `.env` racine non commité) :

```bash
docker compose up -d --build
```

Puis ouvrir `http://localhost:8081`. L'image de l'application est construite par le `Dockerfile` (Maven puis JRE 21, utilisateur non root,
fuseau `Africa/Casablanca`, sonde de santé sur `/api/health`). Le service IA reste sur le réseau interne Compose et n'est pas publié sur l'hôte.
Les données restent dans le volume `postgres_data` entre deux démarrages.

**Seulement la base**, pour lancer l'application depuis l'IDE ou Maven (étape 3) :

```bash
docker compose up -d postgres
```

#### Commandes Docker utiles :
```bash
# Vérifier l'état et la santé du conteneur
docker compose ps

# Consulter les logs en continu
docker compose logs -f postgres
docker compose logs -f ai-service
docker compose logs -f app

# Se connecter directement à la base via psql dans le conteneur
docker exec -it smartcampus-db psql -U smartcampus -d smartcampus

# Arrêter le conteneur
docker compose down

# ATTENTION : supprime également le volume PostgreSQL et toutes les données persistées.
# À utiliser uniquement pour une réinitialisation complète.
docker compose down -v
```

---

### 3. Compilation & Exécution de l'Application

#### Option A : Lancement via le plugin Spring Boot Maven
```bash
mvn spring-boot:run
```

#### Option B : Compilation du JAR et exécution autonome
```bash
# Compiler le projet et exécuter les tests
mvn clean package

# Lancer le fichier JAR généré
java -jar target/smartcampus-1.0.jar
```

L'application démarre et écoute sur `http://localhost:8081`.

---

## 🧪 Exécution des Tests

Le projet intègre des tests unitaires et des tests d'intégration avec base de données :

```bash
# Exécuter l'ensemble des tests automatisés Spring Boot
mvn test

# Exécuter les tests du service IA (depuis ai-service/, aucun appel Gemini réel)
cd ai-service && .venv/bin/pytest
```

Les rapports de tests Spring sont consultables dans le répertoire `target/surefire-reports/`.

---

## 📡 Documentation de l'API REST Actuelle

### 1. État du service (Healthcheck)
- **URL** : `GET /api/health`
- **Authentification** : Aucune
- **Réponse HTTP 200** :
  ```json
  {
    "status": "UP"
  }
  ```

---

### 2. Authentification utilisateur
- **URL** : `POST /api/login`
- **Content-Type** : `application/x-www-form-urlencoded`
- **Paramètres** :
  - `email` : Adresse e-mail (ex: `etudiant@smartcampus.ma`)
  - `password` : Mot de passe (ex: `Campus2026!`)
- **Réponse HTTP 200 (Succès)** :
  ```json
  {
    "token": "U21hcnRDYW1wdXMtVG9rZW4t..."
  }
  ```
- **Codes d'erreur possibles** :
  - `400 Bad Request` : Champs obligatoires manquants ou format d'e-mail invalide.
  - `401 Unauthorized` : E-mail ou mot de passe incorrect.
  - `403 Forbidden` : Compte désactivé par l'administration.
  - `423 Locked` : Compte temporairement verrouillé suite à 3 tentatives infructueuses.

**Exemple d'appel avec cURL :**
```bash
curl -X POST http://localhost:8081/api/login \
     -d "email=etudiant@smartcampus.ma&password=Campus2026!"
```

---

### 3. Consultation du profil connecté
- **URL** : `GET /api/me`
- **En-tête requis** : `Authorization: Bearer <TOKEN>`
- **Réponse HTTP 200 (Succès)** :
  ```json
  {
    "email": "etudiant@smartcampus.ma"
  }
  ```
- **Réponse HTTP 401** : Jeton manquant, invalide ou session expirée.

**Exemple d'appel avec cURL :**
```bash
curl -X GET http://localhost:8081/api/me \
     -H "Authorization: Bearer VOTRE_JETON_ICI"
```

---

### 4. Déconnexion
- **URL** : `POST /api/logout`
- **En-tête requis** : `Authorization: Bearer <TOKEN>`
- **Réponse HTTP 204 No Content** : Déconnexion effectuée et jeton révoqué.
- **Réponse HTTP 401** : Jeton non reconnu ou déjà invalidé.

**Exemple d'appel avec cURL :**
```bash
curl -X POST http://localhost:8081/api/logout \
     -H "Authorization: Bearer VOTRE_JETON_ICI"
```

---

## 🔄 Intégration Continue (CI)

Le projet dispose d'un pipeline d'intégration continue automatisé via **Jenkins** (`Jenkinsfile`) comprenant les étapes suivantes :
1. **Checkout** : Récupération du code source depuis le dépôt Git.
2. **Build** : Compilation du projet sans exécution des tests (`mvn -B clean package -DskipTests`).
3. **Test** : Exécution de la suite de tests (`mvn -B test`) et publication des rapports JUnit XML.
4. **Archive** : Archivage de l'artefact JAR exécutable en cas de succès.

---

## 👥 Auteurs & Contexte Académique

Projet développé dans le cadre des travaux pratiques d'ingénierie logicielle et DevOps :
- **Établissement** : École Nationale des Sciences Appliquées de Khouribga (ENSA Khouribga)
- **Université** : Université Sultan Moulay Slimane
