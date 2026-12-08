# Stratégies de Load Balancing et Qualité de Service (QoS)

> **Projet académique --- Master professionnel Systèmes d'Information
> (M2)**\
> **Auteur :** Adama Seck et Racine Sabaly\
> **Établissement :** Université Alioune Diop de Bambey (UADB), Sénégal\
> **Période :** Décembre 2026

Étude expérimentale de la répartition de charge et de la qualité de
service à l'aide de **Spring Boot**, **Docker Compose**, **Nginx**,
**Envoy** et **Apache JMeter**. Le projet prévoit également une
extension avec **Istio**.

------------------------------------------------------------------------

## Sommaire

1.  [Présentation et objectifs](#1-présentation-et-objectifs)
2.  [Architecture générale](#2-architecture-générale)
3.  [Environnement et prérequis](#3-environnement-et-prérequis)
4.  [Structure du dépôt](#4-structure-du-dépôt)
5.  [API Spring Boot](#5-api-spring-boot)
6.  [Conteneurisation avec Docker
    Compose](#6-conteneurisation-avec-docker-compose)
7.  [Nginx : configuration et
    expériences](#7-nginx--configuration-et-expériences)
8.  [Tests de charge avec JMeter](#8-tests-de-charge-avec-jmeter)
9.  [Envoy : configuration et
    expériences](#9-envoy--configuration-et-expériences)
10. [Comparaison Nginx / Envoy](#10-comparaison-nginx--envoy)
11. [Commandes d'exploitation](#11-commandes-dexploitation)
12. [Résultats et interprétation](#12-résultats-et-interprétation)
13. [Limites et précautions
    méthodologiques](#13-limites-et-précautions-méthodologiques)
14. [Travaux restants : Istio et
    améliorations](#14-travaux-restants--istio-et-améliorations)
15. [Références](#15-références)

------------------------------------------------------------------------

## 1. Présentation et objectifs

### 1.1 Contexte

Un répartiteur de charge (*load balancer*) se place devant plusieurs
instances d'une même application. Il reçoit les requêtes des clients et
les distribue vers les serveurs disponibles. Il joue généralement aussi
le rôle de reverse proxy : le client utilise un point d'entrée unique
sans avoir à connaître les adresses des serveurs internes.

Ce projet construit une plateforme expérimentale afin d'étudier l'effet
de différentes solutions de répartition sur la **qualité de service
(QoS)**. La démarche consiste à déployer une API REST Spring Boot en
trois instances indépendantes, à placer Nginx puis Envoy devant ces
instances et à mesurer les performances avec JMeter.

La comparaison prévue porte sur trois technologies : Nginx, Envoy et
Istio. À la date de cette version du README, les expériences Nginx et
Envoy sont réalisées. Le volet Istio et la comparaison finale à trois
solutions restent à effectuer.

### 1.2 Objectifs

-   Développer une API REST simple qui permet d'identifier l'instance
    ayant traité une requête.
-   Exécuter trois instances de l'API sur des ports distincts.
-   Conteneuriser les services avec Docker et Docker Compose.
-   Configurer Nginx et Envoy comme reverse proxies et répartiteurs de
    charge.
-   Observer la répartition Round Robin et le comportement lors de
    l'indisponibilité d'un backend.
-   Mesurer les temps de réponse, les percentiles, le débit et le taux
    d'erreur avec JMeter.
-   Comparer les mesures Nginx et Envoy sur des scénarios identiques.
-   Étendre ultérieurement l'étude à Istio.

### 1.3 Indicateurs QoS

  -----------------------------------------------------------------------
  Indicateur                          Signification
  ----------------------------------- -----------------------------------
  Temps de réponse / latence          Durée entre l'envoi d'une requête
                                      et la réception de la réponse, en
                                      ms.

  Moyenne / médiane                   Temps moyen et valeur centrale des
                                      temps de réponse.

  P90 / P95 / P99                     Temps sous lequel se terminent
                                      respectivement 90 %, 95 % et 99 %
                                      des requêtes.

  Maximum                             Temps de réponse le plus élevé
                                      observé.

  Throughput                          Nombre de requêtes traitées par
                                      seconde.

  Error %                             Proportion de requêtes en échec
                                      selon l'assertion configurée.

  Disponibilité                       Capacité à continuer de répondre
                                      lorsqu'un backend devient
                                      indisponible.
  -----------------------------------------------------------------------

### 1.4 Algorithmes considérés

-   **Round Robin** : distribue les requêtes successivement entre les
    serveurs disponibles.
-   **Least Connections** : privilégie le serveur ayant le moins de
    connexions actives.
-   **IP Hash** : associe un client à un serveur selon son adresse IP.

Round Robin est utilisé pour les mesures comparatives Nginx / Envoy afin
de conserver la même politique de répartition. Least Connections a fait
l'objet d'une première expérience fonctionnelle avec Nginx. IP Hash est
reporté.

------------------------------------------------------------------------

## 2. Architecture générale

### 2.1 Vue logique

``` text
                       Clients / JMeter
                              |
                  +-----------+-----------+
                  |                       |
             Nginx :8085              Envoy :8086
                  |                       |
                  +-----------+-----------+
                              |
                 Réseau Docker Compose
                              |
             +----------------+----------------+
             |                |                |
        Backend 1         Backend 2         Backend 3
        :8090             :8091             :8092
        Spring Boot       Spring Boot       Spring Boot
```

Nginx et Envoy sont exécutés en parallèle. Ils utilisent les mêmes trois
backends, mais disposent de points d'entrée distincts. Cela permet de
rejouer les mêmes scénarios JMeter sans supprimer ou remplacer Nginx.

### 2.2 Convention des ports

  Composant                   Port sur l'hôte   Port dans le conteneur
  ------------------------- ----------------- ------------------------
  Backend 1                              8090                     8090
  Backend 2                              8091                     8091
  Backend 3                              8092                     8092
  Nginx                                  8085                       80
  Envoy (trafic HTTP)                    8086                    10000
  Envoy (interface admin)                9901                     9901

Le port 8080 est déjà utilisé par un autre service de la machine
(Jenkins) et n'est pas utilisé par ce projet. Les autres conteneurs
présents sur la machine ne doivent pas être arrêtés ou modifiés pour
exécuter les expériences de ce dépôt.

### 2.3 Réseau Docker

Docker Compose crée le réseau :

``` text
load-balancing-qos_default
```

Les conteneurs communiquent entre eux à travers ce réseau. Les adresses
IP internes peuvent changer lors d'une recréation ; il est donc
préférable d'utiliser les noms DNS des conteneurs/services.

**Attention aux ports internes :** les backends n'écoutent pas tous sur
8090. Backend 1 écoute sur 8090, Backend 2 sur 8091 et Backend 3 sur
8092. Envoy doit donc utiliser respectivement `lb-backend-1:8090`,
`lb-backend-2:8091` et `lb-backend-3:8092`.

------------------------------------------------------------------------

## 3. Environnement et prérequis

Environnement utilisé lors des expériences :

  Outil            Version / configuration relevée
  ---------------- -----------------------------------------------
  Système          Ubuntu 26.04 LTS
  Java             OpenJDK 17
  Spring Boot      4.2.0
  Maven            3.8.7
  Docker           29.9.2
  Docker Compose   plugin 5.x (version relevée selon la session)
  Nginx            image Docker `nginx:stable`
  Envoy            image Docker `envoyproxy/envoy:v1.35.4`
  Apache JMeter    5.6.3
  JMeter local     `~/Bureau/LOGICIELS/apache-jmeter-5.6.3`

Prérequis : - Java 17 ; - Docker Engine et le plugin Docker Compose ; -
Apache JMeter 5.6.3 ; - accès au registre Docker pour récupérer les
images lors du premier lancement ; - les ports listés dans le tableau
précédent disponibles.

Les commandes ci-dessous supposent un terminal Bash sous Linux.

------------------------------------------------------------------------

## 4. Structure du dépôt

Structure fonctionnelle observée :

``` text
load-balancing-qos/
├── backend/
│   ├── Dockerfile
│   ├── pom.xml
│   ├── mvnw
│   └── src/
├── docker-compose.yml
├── nginx/
│   └── nginx.conf
├── envoy/
│   └── envoy.yaml
├── tests/
│   └── jmeter/
│       ├── nginx-test.jmx
│       ├── nginx-100-users.jmx
│       ├── nginx-slow.jmx
│       ├── nginx-slow-100-users.jmx
│       ├── envoy-info-50.jmx
│       ├── envoy-info-100.jmx
│       ├── envoy-slow-50.jmx
│       └── envoy-slow-100.jmx
└── results/
    ├── nginx/
    │   ├── *.jtl
    │   ├── report*/
    │   └── observations*.txt
    ├── envoy/
    │   ├── info-50/
    │   ├── info-100/
    │   ├── slow-50/
    │   └── slow-100/
    └── comparaison/
        └── generer-graphiques.py
```

Les rapports HTML sont générés dans les sous-dossiers `report/`. Les
fichiers `.jtl` contiennent les résultats bruts de JMeter. Les fichiers
`statistics.json` contiennent les statistiques agrégées du tableau de
bord JMeter.

------------------------------------------------------------------------

## 5. API Spring Boot

### 5.1 Création

L'API a été générée avec Spring Initializr avec les paramètres suivants
:

  Paramètre     Valeur
  ------------- -----------------------
  Project       Maven
  Language      Java
  Spring Boot   4.2.0
  Group         `sn.edu.uadb`
  Artifact      `backend`
  Package       `sn.edu.uadb.backend`
  Packaging     Jar
  Java          17
  Dépendance    Spring Web

### 5.2 Endpoints

Le contrôleur REST expose quatre endpoints :

  -----------------------------------------------------------------------
  Endpoint                            Fonction
  ----------------------------------- -----------------------------------
  `GET /api/hello`                    Retourne un message de bienvenue et
                                      le nom de l'instance.

  `GET /api/health`                   Retourne l'état `UP` et le nom de
                                      l'instance.

  `GET /api/info`                     Retourne le nom de l'application et
                                      l'instance qui a répondu.

  `GET /api/slow`                     Attend environ 3 secondes puis
                                      retourne une réponse identifiant
                                      l'instance.
  -----------------------------------------------------------------------

Exemple de réponse de `/api/info` :

``` json
{
  "application": "Load Balancing QoS",
  "instance": "backend-1"
}
```

L'identifiant est lu depuis la variable d'environnement `INSTANCE_NAME`.
La durée de `/api/slow` est simulée avec `Thread.sleep(3000)`.

### 5.3 Configuration du port

Dans `application.properties` :

``` properties
server.port=${SERVER_PORT:8090}
```

La variable `SERVER_PORT` permet de lancer le même code sur des ports
différents. Sans variable, le port par défaut est 8090.

### 5.4 Tester une instance en local

Depuis le dossier `backend/` :

``` bash
./mvnw spring-boot:run
```

Dans un autre terminal :

``` bash
curl http://localhost:8090/api/hello
curl http://localhost:8090/api/health
curl http://localhost:8090/api/info
time curl http://localhost:8090/api/slow
```

------------------------------------------------------------------------

## 6. Conteneurisation avec Docker Compose

### 6.1 Dockerfile

Le Dockerfile utilise une construction en deux étapes : 1. une image JDK
pour télécharger les dépendances et compiler l'application ; 2. une
image JRE pour exécuter le JAR final.

Cette approche évite de conserver l'environnement complet de compilation
dans l'image d'exécution.

### 6.2 Services Docker Compose

Le fichier `docker-compose.yml` définit trois services backend :

-   `backend-1` : `SERVER_PORT=8090`, `INSTANCE_NAME=backend-1`, port
    `8090:8090` ;
-   `backend-2` : `SERVER_PORT=8091`, `INSTANCE_NAME=backend-2`, port
    `8091:8091` ;
-   `backend-3` : `SERVER_PORT=8092`, `INSTANCE_NAME=backend-3`, port
    `8092:8092`.

Le service Nginx est également défini dans ce fichier et publie le port
`8085:80`.

### 6.3 Démarrage

Depuis la racine du dépôt :

``` bash
cd ~/Bureau/MES_PROJETS/load-balancing-qos
docker compose up -d --build
```

Vérifier les conteneurs :

``` bash
docker ps --filter "name=lb-"
```

Vérifier directement les trois backends :

``` bash
curl http://localhost:8090/api/info
curl http://localhost:8091/api/info
curl http://localhost:8092/api/info
```

Les réponses doivent identifier respectivement `backend-1`, `backend-2`
et `backend-3`.

Vérifier le réseau :

``` bash
docker network inspect load-balancing-qos_default
```

------------------------------------------------------------------------

## 7. Nginx : configuration et expériences

### 7.1 Configuration

Le fichier `nginx/nginx.conf` définit un groupe `upstream` composé des
trois backends :

``` nginx
events {
    worker_connections 1024;
}

http {
    upstream backend_servers {
        server backend-1:8090;
        server backend-2:8091;
        server backend-3:8092;
    }

    server {
        listen 80;

        location / {
            proxy_pass http://backend_servers;

            proxy_set_header Host $host;
            proxy_set_header X-Real-IP $remote_addr;
            proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
            proxy_set_header X-Forwarded-Proto $scheme;
        }
    }
}
```

Aucune directive de politique n'étant précisée dans cet upstream, Nginx
utilise Round Robin par défaut.

### 7.2 Démarrage et vérification

``` bash
docker compose up -d
docker logs --tail 50 lb-nginx
docker exec lb-nginx nginx -t
curl -s http://localhost:8085/api/info
```

Le test de syntaxe doit confirmer que la configuration est correcte.

### 7.3 Vérifier Round Robin

``` bash
for i in {1..12}; do
    curl -s http://localhost:8085/api/info
    echo
done
```

Sur une série de 12 requêtes avec les trois backends disponibles,
l'expérience a donné quatre réponses par instance (4 / 4 / 4), soit une
répartition égale.

### 7.4 Expérience Least Connections

Pour cette expérience, la directive suivante a été ajoutée dans le bloc
`upstream` :

``` nginx
least_conn;
```

Puis la configuration a été testée et rechargée :

``` bash
docker exec lb-nginx nginx -t
docker exec lb-nginx nginx -s reload
```

Six requêtes `/api/slow` ont été lancées simultanément :

``` bash
for i in {1..6}; do
    curl -s http://localhost:8085/api/slow &
done
wait
```

Les deux répétitions ont observé une distribution 2 / 2 / 2. Ce résultat
confirme le fonctionnement dans ce scénario, mais ne démontre pas que
Least Connections est supérieur à Round Robin : les trois backends sont
identiques et toutes les requêtes ont une durée similaire.

Pour les expériences suivantes, la configuration a été remise en Round
Robin en retirant `least_conn;`.

### 7.5 Tolérance aux pannes

Arrêter Backend 2 :

``` bash
docker stop lb-backend-2
```

Envoyer 12 requêtes :

``` bash
for i in {1..12}; do
    curl -s http://localhost:8085/api/info
    echo
done
```

Pendant cette expérience, Nginx a continué à répondre avec Backend 1 et
Backend 3. La distribution observée était de 6 / 0 / 6, sans erreur
visible côté client.

Redémarrer Backend 2 :

``` bash
docker start lb-backend-2
sleep 5
```

Puis vérifier sa réintégration :

``` bash
for i in {1..12}; do
    curl -s http://localhost:8085/api/info
    echo
done
```

Les trois instances ont de nouveau participé à la répartition. Il s'agit
d'une observation de reprise après redémarrage dans ce scénario, et non
d'une mesure de disponibilité à long terme.

------------------------------------------------------------------------

## 8. Tests de charge avec JMeter

### 8.1 Version et exécution

La version utilisée est Apache JMeter 5.6.3, installée localement dans :

``` text
~/Bureau/LOGICIELS/apache-jmeter-5.6.3
```

Définir une variable pour simplifier les commandes :

``` bash
J=~/Bureau/LOGICIELS/apache-jmeter-5.6.3/bin/jmeter
```

Les tests sont lancés en mode non graphique (`-n`) afin de limiter la
consommation de ressources pendant les mesures.

Options utilisées :

  -----------------------------------------------------------------------
  Option                              Fonction
  ----------------------------------- -----------------------------------
  `-n`                                Mode non graphique.

  `-t fichier.jmx`                    Plan de test à exécuter.

  `-l fichier.jtl`                    Fichier de résultats bruts.

  `-g fichier.jtl`                    Génération d'un tableau de bord
                                      depuis les résultats existants.

  `-o dossier`                        Dossier de sortie du rapport HTML ;
                                      il doit être vide ou inexistant.
  -----------------------------------------------------------------------

Les avertissements `StatusConsoleListener` relatifs au *package
scanning* sont des avertissements de journalisation de JMeter. Ils n'ont
pas empêché l'exécution des tests observés.

### 8.2 Paramètres communs des scénarios

  Paramètre                   Scénario 50 utilisateurs   Scénario 100 utilisateurs
  ------------------------- -------------------------- ---------------------------
  Utilisateurs simultanés                           50                         100
  Ramp-up                                         10 s                        10 s
  Boucles par utilisateur                           10                          10
  Requêtes prévues                                 500                       1 000

Une assertion JMeter vérifie que la réponse HTTP est `200`. Le taux
d'erreur rapporté correspond à cette assertion.

### 8.3 Scénarios

Quatre scénarios sont utilisés pour chaque répartiteur :

  Scénario   Endpoint        Utilisateurs   Requêtes
  ---------- ------------- -------------- ----------
  Info 50    `/api/info`               50        500
  Info 100   `/api/info`              100      1 000
  Slow 50    `/api/slow`               50        500
  Slow 100   `/api/slow`              100      1 000

Les scénarios Envoy sont des copies des plans Nginx, avec le port cible
changé de 8085 à 8086. Les paramètres de charge et les endpoints sont
conservés.

### 8.4 Exécuter les tests Nginx

Exemple pour `/api/info`, 50 utilisateurs :

``` bash
$J -n \
  -t tests/jmeter/nginx-test.jmx \
  -l results/nginx/nginx-test.jtl \
  -e \
  -o results/nginx/report
```

Pour les autres plans Nginx :

``` bash
$J -n -t tests/jmeter/nginx-100-users.jmx \
  -l results/nginx/nginx-100-users.jtl \
  -e -o results/nginx/report-100-users

$J -n -t tests/jmeter/nginx-slow.jmx \
  -l results/nginx/nginx-slow.jtl \
  -e -o results/nginx/report-slow

$J -n -t tests/jmeter/nginx-slow-100-users.jmx \
  -l results/nginx/nginx-slow-100-users.jtl \
  -e -o results/nginx/report-slow-100-users
```

### 8.5 Exécuter les tests Envoy

Les plans Envoy sont : - `tests/jmeter/envoy-info-50.jmx` -
`tests/jmeter/envoy-info-100.jmx` - `tests/jmeter/envoy-slow-50.jmx` -
`tests/jmeter/envoy-slow-100.jmx`

Ils ciblent `localhost:8086`.

Commandes :

``` bash
$J -n -t tests/jmeter/envoy-info-50.jmx \
  -l results/envoy/info-50/results.jtl \
  -e -o results/envoy/info-50/report

$J -n -t tests/jmeter/envoy-info-100.jmx \
  -l results/envoy/info-100/results.jtl \
  -e -o results/envoy/info-100/report

$J -n -t tests/jmeter/envoy-slow-50.jmx \
  -l results/envoy/slow-50/results.jtl \
  -e -o results/envoy/slow-50/report

$J -n -t tests/jmeter/envoy-slow-100.jmx \
  -l results/envoy/slow-100/results.jtl \
  -e -o results/envoy/slow-100/report
```

Si les résultats bruts existent déjà et qu'il faut uniquement
reconstruire le rapport HTML, utiliser `-g` et `-o` :

``` bash
$J -g results/envoy/info-50/results.jtl \
  -o results/envoy/info-50/report
```

**Important :** JMeter refuse d'écrire dans un dossier de rapport qui
n'est pas vide. Ne relancez pas `-g` vers un dossier déjà rempli. Pour
régénérer un rapport, choisir un nouveau dossier de sortie ou supprimer
uniquement le dossier de rapport concerné après avoir vérifié son
chemin. Ne supprimez pas les fichiers `.jtl` si vous souhaitez conserver
les résultats bruts.

### 8.6 Lire les statistiques

Exemple :

``` bash
cat results/envoy/info-50/report/statistics.json
```

Pour extraire rapidement les indicateurs des rapports :

``` bash
for f in \
  results/nginx/report/statistics.json \
  results/nginx/report-100-users/statistics.json \
  results/nginx/report-slow/statistics.json \
  results/nginx/report-slow-100-users/statistics.json \
  results/envoy/info-50/report/statistics.json \
  results/envoy/info-100/report/statistics.json \
  results/envoy/slow-50/report/statistics.json \
  results/envoy/slow-100/report/statistics.json
do
    echo "========== $f =========="
    grep -E '"sampleCount"|"errorPct"|"meanResTime"|"medianResTime"|"maxResTime"|"pct1ResTime"|"pct2ResTime"|"pct3ResTime"|"throughput"' "$f" | head -9
done
```

Dans le JSON JMeter, `pct1ResTime`, `pct2ResTime` et `pct3ResTime`
correspondent respectivement aux percentiles 90, 95 et 99.

------------------------------------------------------------------------

## 9. Envoy : configuration et expériences

### 9.1 Déploiement parallèle

Envoy est ajouté sans supprimer ni modifier le service Nginx. Le
conteneur Envoy est raccordé au réseau Docker existant
`load-balancing-qos_default`.

Image utilisée :

``` text
envoyproxy/envoy:v1.35.4
```

Ports publiés : - `8086` sur l'hôte vers `10000` dans le conteneur pour
les requêtes HTTP ; - `9901` pour l'interface d'administration.

### 9.2 Configuration `envoy/envoy.yaml`

La configuration utilise : - un **Listener** sur le port 10000 ; - un
filtre HTTP Connection Manager ; - une route qui envoie les requêtes
vers `backend_cluster` ; - un **Cluster** en découverte `STRICT_DNS` ; -
la politique `ROUND_ROBIN` ; - trois endpoints backend ; - l'interface
d'administration sur le port 9901.

Configuration utilisée :

``` yaml
static_resources:
  listeners:
    - name: listener_http
      address:
        socket_address:
          address: 0.0.0.0
          port_value: 10000
      filter_chains:
        - filters:
            - name: envoy.filters.network.http_connection_manager
              typed_config:
                "@type": type.googleapis.com/envoy.extensions.filters.network.http_connection_manager.v3.HttpConnectionManager
                stat_prefix: ingress_http
                route_config:
                  name: local_route
                  virtual_hosts:
                    - name: backend_service
                      domains: ["*"]
                      routes:
                        - match:
                            prefix: "/"
                          route:
                            cluster: backend_cluster
                http_filters:
                  - name: envoy.filters.http.router
                    typed_config:
                      "@type": type.googleapis.com/envoy.extensions.filters.http.router.v3.Router

  clusters:
    - name: backend_cluster
      connect_timeout: 5s
      type: STRICT_DNS
      lb_policy: ROUND_ROBIN
      load_assignment:
        cluster_name: backend_cluster
        endpoints:
          - lb_endpoints:
              - endpoint:
                  address:
                    socket_address:
                      address: lb-backend-1
                      port_value: 8090
              - endpoint:
                  address:
                    socket_address:
                      address: lb-backend-2
                      port_value: 8091
              - endpoint:
                  address:
                    socket_address:
                      address: lb-backend-3
                      port_value: 8092

admin:
  address:
    socket_address:
      address: 0.0.0.0
      port_value: 9901
```

**Point important rencontré pendant le déploiement :** les trois
backends n'écoutent pas tous sur le port 8090. Une première
configuration Envoy utilisant 8090 pour les trois endpoints a provoqué
des refus de connexion vers Backend 2 et Backend 3. La correction a
consisté à utiliser 8091 pour `lb-backend-2` et 8092 pour
`lb-backend-3`. Après redémarrage, les trois endpoints ont répondu
correctement.

### 9.3 Démarrer Envoy

Depuis la racine du projet :

``` bash
docker run -d \
  --name lb-envoy \
  --network load-balancing-qos_default \
  -p 8086:10000 \
  -p 9901:9901 \
  -v "$(pwd)/envoy/envoy.yaml:/etc/envoy/envoy.yaml:ro" \
  envoyproxy/envoy:v1.35.4 \
  -c /etc/envoy/envoy.yaml
```

Si le conteneur `lb-envoy` existe déjà, ne relancez pas cette commande
telle quelle. Pour appliquer une modification du fichier monté :

``` bash
docker restart lb-envoy
```

### 9.4 Vérifier Envoy

État du conteneur :

``` bash
docker ps --filter "name=lb-envoy"
docker logs --tail 50 lb-envoy
```

Tester la répartition :

``` bash
for i in {1..12}; do
    curl -s http://localhost:8086/api/info
    echo
done
```

Les trois identifiants doivent apparaître.

Consulter l'état des endpoints et les compteurs du cluster :

``` bash
curl -s http://localhost:9901/clusters
```

Filtrer les informations utiles :

``` bash
curl -s http://localhost:9901/clusters \
  | grep -E 'hostname|rq_success|cx_connect_fail'
```

Après correction des ports, les compteurs observés ont indiqué : -
`lb-backend-1` : 4 requêtes réussies, 0 échec de connexion ; -
`lb-backend-2` : 4 requêtes réussies, 0 échec de connexion ; -
`lb-backend-3` : 4 requêtes réussies, 0 échec de connexion.

Cela valide la répartition des 12 requêtes de vérification dans cette
exécution.

------------------------------------------------------------------------

## 10. Comparaison Nginx / Envoy

### 10.1 Résultats `/api/info`

    Utilisateurs Mesure                 Nginx          Envoy
  -------------- ------------- -------------- --------------
              50 Requêtes                 500            500
              50 Temps moyen          3,80 ms        3,03 ms
              50 Médiane                 3 ms           3 ms
              50 P90                     5 ms           5 ms
              50 P95                     6 ms           5 ms
              50 P99                     8 ms           7 ms
              50 Maximum                45 ms          36 ms
              50 Débit            51,60 req/s    51,63 req/s
              50 Erreurs                  0 %            0 %
             100 Requêtes               1 000          1 000
             100 Temps moyen          3,29 ms        2,89 ms
             100 Médiane                 3 ms           2 ms
             100 P90                     5 ms           4 ms
             100 P95                     6 ms           5 ms
             100 P99                     9 ms           7 ms
             100 Maximum                53 ms          52 ms
             100 Débit           102,47 req/s   102,59 req/s
             100 Erreurs                  0 %            0 %

### 10.2 Résultats `/api/slow`

    Utilisateurs Mesure                Nginx         Envoy
  -------------- ------------- ------------- -------------
              50 Requêtes                500           500
              50 Temps moyen     3 003,85 ms   3 003,62 ms
              50 Médiane            3 004 ms      3 003 ms
              50 P90                3 005 ms      3 005 ms
              50 P95                3 006 ms      3 005 ms
              50 P99             3 008,99 ms   3 011,99 ms
              50 Maximum            3 044 ms      3 052 ms
              50 Débit           12,59 req/s   12,63 req/s
              50 Erreurs                 0 %           0 %
             100 Requêtes              1 000         1 000
             100 Temps moyen     3 003,44 ms   3 003,11 ms
             100 Médiane            3 003 ms      3 003 ms
             100 P90                3 005 ms      3 004 ms
             100 P95                3 005 ms      3 005 ms
             100 P99                3 008 ms      3 007 ms
             100 Maximum            3 055 ms      3 051 ms
             100 Débit           25,14 req/s   25,15 req/s
             100 Erreurs                 0 %           0 %


### 10.4 Résultats Envoy avec IP Hash

| Scénario | Requêtes | Moyenne | Médiane | P90 | P95 | P99 | Maximum | Débit | Erreurs |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Info 50 | 500 | 2,50 ms | 2 ms | 4 ms | 4 ms | 5 ms | 34 ms | 51,62 req/s | 0 % |
| Info 100 | 1 000 | 2,59 ms | 2 ms | 4 ms | 4 ms | 6 ms | 153 ms | 102,76 req/s | 0 % |
| Slow 50 | 500 | 3 003,40 ms | 3 003 ms | 3 004 ms | 3 005 ms | 3 018,97 ms | 3 081 ms | 12,61 req/s | 0 % |
| Slow 100 | 1 000 | 3 002,99 ms | 3 003 ms | 3 004 ms | 3 005 ms | 3 014,99 ms | 3 045 ms | 25,14 req/s | 0 % |

Les quatre scénarios ont été exécutés avec un taux d'erreur nul selon l'assertion HTTP 200 configurée dans JMeter.

Les résultats montrent des temps de réponse proches de ceux observés avec Round Robin. Pour `/api/slow`, la durée reste dominée par le délai applicatif simulé d'environ trois secondes.

IP Hash et Round Robin répondent toutefois à des objectifs différents : Round Robin répartit successivement les requêtes entre les backends, tandis qu'IP Hash privilégie la persistance d'un même backend pour une adresse IP source donnée.

Les tests étant lancés depuis une seule machine, les utilisateurs virtuels JMeter partagent la même adresse IP source. Cette expérience permet donc d'observer l'affinité client-backend, mais pas de mesurer une répartition entre plusieurs adresses IP clientes.

### 10.3 Interprétation prudente

Dans les huit scénarios exécutés, Nginx et Envoy ont traité toutes les
requêtes avec un taux d'erreur nul selon l'assertion HTTP 200.

Pour `/api/info`, les latences mesurées sont de quelques millisecondes.
Envoy présente ici des moyennes légèrement inférieures dans les deux
scénarios, tandis que les débits sont pratiquement identiques.

Pour `/api/slow`, le temps de réponse est proche de trois secondes pour
les deux solutions, ce qui correspond au délai simulé dans l'application
Spring Boot. Les débits et les latences sont également très proches.

Ces mesures ne permettent pas de conclure qu'Envoy est globalement plus
performant que Nginx. Les écarts sont faibles et les tests sont courts.
Il faudrait répéter les tests, contrôler l'environnement, augmenter
progressivement la charge et examiner les ressources CPU/mémoire avant
de tirer une conclusion générale.

------------------------------------------------------------------------

## 11. Commandes d'exploitation

### 11.1 Se placer dans le projet

``` bash
cd ~/Bureau/MES_PROJETS/load-balancing-qos
```

### 11.2 Voir les conteneurs du projet

``` bash
docker ps --filter "name=lb-" \
  --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
```

### 11.3 Voir les logs

``` bash
docker logs --tail 50 lb-nginx
docker logs --tail 50 lb-envoy
docker logs --tail 30 lb-backend-1
docker logs --tail 30 lb-backend-2
docker logs --tail 30 lb-backend-3
```

### 11.4 Tester les points d'entrée

``` bash
curl -i http://localhost:8085/api/info
curl -i http://localhost:8086/api/info
```

### 11.5 Vérifier les configurations

``` bash
docker exec lb-nginx nginx -t
curl -s http://localhost:9901/clusters
```

### 11.6 Lister les résultats

``` bash
find results -maxdepth 4 -type f | sort
```

### 11.7 Précaution avant arrêt

Ne pas utiliser `docker compose down` ou arrêter tous les conteneurs
Docker de la machine sans vérifier les conséquences. La machine héberge
d'autres projets et services indépendants. Pour ce projet, cibler
uniquement les conteneurs `lb-*` concernés.

------------------------------------------------------------------------

## 12. Résultats et interprétation

### 12.1 Synthèse des expériences réalisées

  -----------------------------------------------------------------------
  Technologie             Expérience              État
  ----------------------- ----------------------- -----------------------
  Spring Boot             Quatre endpoints REST   Réalisé

  Docker Compose          Trois instances         Réalisé
                          indépendantes           

  Nginx                   Round Robin             Réalisé

  Nginx                   Least Connections, six  Réalisé, résultat non
                          requêtes simultanées    discriminant

  Nginx                   Arrêt puis redémarrage  Réalisé
                          d'un backend            

  Nginx + JMeter          `/api/info`, 50 et 100  Réalisé
                          utilisateurs            

  Nginx + JMeter          `/api/slow`, 50 et 100  Réalisé
                          utilisateurs            

  Envoy                   Configuration statique  Réalisé
                          et cluster Round Robin  

  Envoy                   Vérification des trois  Réalisé
                          endpoints               

  Envoy + JMeter          Quatre scénarios        Réalisé
                          identiques              

  Comparaison             Nginx / Envoy sur les   Mesures disponibles
                          quatre scénarios        

  Istio                   Déploiement et          À faire
                          expériences             
  -----------------------------------------------------------------------

### 12.2 Nombre total de requêtes

-   Nginx : 3 000 requêtes JMeter, 0 % d'erreur.
-   Envoy Round Robin : 3 000 requêtes JMeter, 0 % d'erreur.
-   Envoy IP Hash : 3 000 requêtes JMeter, 0 % d'erreur.
-   Total : 9 000 requêtes sur les douze scénarios, sans erreur HTTP
    détectée par l'assertion configurée.

Les vérifications fonctionnelles par `curl` sont distinctes de ces 6 000
requêtes JMeter.

------------------------------------------------------------------------

## 13. Limites et précautions méthodologiques

-   Les tests ont été exécutés avec 50 et 100 utilisateurs, sur des
    durées courtes.
-   Les résultats ne constituent pas une mesure de capacité maximale ni
    un test de saturation.
-   Les tests `/api/slow` sont dominés par le délai applicatif simulé de
    trois secondes.
-   JMeter mesure le résultat vu par le client ; il ne fournit pas à lui
    seul la distribution des requêtes par backend.
-   La répartition a été vérifiée séparément avec `curl` et, pour Envoy,
    avec les compteurs du cluster.
-   Les résultats sont des mesures ponctuelles sur une machine donnée.
    La charge système et les autres services actifs peuvent influencer
    les chiffres.
-   La configuration Envoy utilise ici des endpoints définis
    statiquement dans le fichier YAML, avec résolution DNS `STRICT_DNS`.
    Ce n'est pas encore une architecture de service mesh.
-   Les résultats ne permettent pas d'affirmer une supériorité générale
    de l'un des deux proxies.

Pour renforcer la comparaison : 1. répéter chaque scénario plusieurs
fois ; 2. conserver les mêmes conditions d'exécution ; 3. relever
l'utilisation CPU et mémoire ; 4. augmenter graduellement la charge (par
exemple 200 puis 300 utilisateurs) ; 5. tester le comportement pendant
l'arrêt d'un backend sous charge ; 6. documenter les résultats et les
éventuelles variations.

------------------------------------------------------------------------

## 14. Travaux restants : Istio et améliorations

### 14.1 Étape Istio

Le prochain grand volet consiste à déployer l'application dans un
environnement Kubernetes avec Istio afin d'étudier les fonctions de
service mesh et de comparer les résultats avec Nginx et Envoy.

Travaux à prévoir : - préparer un cluster Kubernetes adapté à la machine
; - déployer les trois instances backend ; - installer et configurer
Istio ; - exposer l'application via la passerelle Istio ; - vérifier le
routage et la disponibilité ; - rejouer les mêmes quatre scénarios
JMeter ; - collecter les métriques et comparer les trois solutions.

**Istio n'est pas encore installé ni testé dans la version actuelle du
projet.**

### 14.2 Améliorations complémentaires

-   Réaliser des tests à 200 et 300 utilisateurs.
-   Tester une panne backend pendant une campagne JMeter.
-   Comparer des backends avec des temps de traitement différents.
-   Répéter les tests et calculer des statistiques consolidées.
-   Compléter les graphiques de comparaison à partir des fichiers
    `statistics.json`.

------------------------------------------------------------------------

## 15. Références

-   [Documentation officielle Envoy --- Configuration
    statique](https://www.envoyproxy.io/docs/envoy/v1.35.4/start/quick-start/configuration-static)
-   [Documentation officielle Envoy --- Algorithmes de
    répartition](https://www.envoyproxy.io/docs/envoy/latest/intro/arch_overview/upstream/load_balancing/load_balancers.html)
-   [Documentation officielle Docker
    Compose](https://docs.docker.com/compose/)
-   [Documentation officielle Apache
    JMeter](https://jmeter.apache.org/usermanual/)

------------------------------------------------------------------------

## Auteur

**Adama Seck - Racine Sabaly**\
Master professionnel Systèmes d'Information (M2)\
Université Alioune Diop de Bambey --- Sénégal\
Décembre 2026
# load-balancing-qos
