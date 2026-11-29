# 🎓 SmartCampus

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
  - Initialisation automatique d'un compte de démonstration au démarrage (`CommandLineRunner`).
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
  - Agent conversationnel pour assister les étudiants et enseignants (recherche rapide d'une salle libre, consultation des horaires, FAQ campus).
- **Tableau de Bord Décisionnel & Statistiques** :
  - Métriques d'occupation des espaces, taux d'utilisation par département et indicateurs d'aide à la décision.

---

## 🛠️ Stack Technique

| Domaine | Technologies |
| :--- | :--- |
| **Langage** | **Java 21** (LTS) |
| **Framework Backend** | **Spring Boot 3.5.7** (`spring-boot-starter-web`, `spring-boot-starter-data-jpa`) |
| **Base de Données** | **PostgreSQL 17** (Conteneurisé via Docker) |
| **ORM & Persistance** | **Spring Data JPA / Hibernate** |
| **Conteneurisation** | **Docker & Docker Compose** |
| **Tests** | **JUnit 5, MockMvc, Spring Boot Test** |
| **Build & Dépendances** | **Apache Maven** |
| **Intégration Continue (CI)** | **Jenkins** (`Jenkinsfile` déclaratif) |

---

## 📁 Structure du Projet

```text
smartcampus/
├── docker-compose.yml          # Définition du conteneur PostgreSQL 17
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
    │   │   │   └── AuthConfig.java           # Déclaration des Beans Spring & init démo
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

### Compte de démonstration pré-configuré :
Au premier démarrage avec la base de données, un utilisateur de test est automatiquement créé si absent :
- **E-mail** : `etudiant@smartcampus.ma` (configurable via `SC_DEMO_EMAIL`)
- **Mot de passe** : `Campus2026!` (configurable via `SC_DEMO_PASSWORD`)
- **Rôle** : `STUDENT`

> **Attention :** Ce compte est réservé aux tests en environnement local. Il ne doit pas être utilisé en production.

---

## 📦 Installation & Démarrage

### 1. Prérequis
Assurez-vous d'avoir installé sur votre machine :
- **JDK 21** ou supérieur
- **Apache Maven 3.9+**
- **Docker** et **Docker Compose**

---

### 2. Démarrage de la Base de Données (Docker Compose)

Lancez l'instance PostgreSQL à la racine du projet :

```bash
docker compose up -d
```

#### Commandes Docker utiles :
```bash
# Vérifier l'état et la santé du conteneur
docker compose ps

# Consulter les logs PostgreSQL en continu
docker compose logs -f postgres

# Se connecter directement à la base via psql dans le conteneur
docker exec -it smartcampus-db psql -U smartcampus -d smartcampus

# Arrêter le conteneur
docker compose down

# ATTENTION : supprime également le volume PostgreSQL et toutes les données persistées.
# À utiliser uniquement pour une réinitialisation complète.
docker compose down -v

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
# Exécuter l'ensemble des tests automatisés
mvn test
```

Les rapports de tests sont consultables dans le répertoire `target/surefire-reports/`.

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
- **Dépôt GitHub** : [Zineb-Azaroual/smartcampus](https://github.com/Zineb-Azaroual/smartcampus)
