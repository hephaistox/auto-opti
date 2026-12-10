# Notes d'extraction de l'architecture — 2026-12-08

Branche `specy`, commit `0d024a8`. Fichiers : `auto_opti.arch`, `stack-binding.yaml`, `.arch.meta.json`.

## Confiance

| Aspect | Confiance | Fondement |
|---|---|---|
| Conteneurs | haute | `deps.edn` (`:paths`), `shadow-cljs.edn`, arborescence `src/{cljc,clj,cljs}`, workflows |
| Découpage en composants | moyenne | un composant par espace de noms public et ses `impl/` ; `GenerateursPortables` et `AdaptateurKixi` séparés pour montrer les technologies |
| Contrats d'interface | moyenne | protocoles et signatures lus dans le code ; noms d'opération traduits (nom Clojure en description) ; types des maps déduits des déstructurations et des schémas Malli |
| Connecteurs | haute | `require` relevés espace de noms par espace de noms |
| Consommateurs | haute | grep `auto-opti` dans `auto_sim` et `auto_js`, `deps.edn` de chaque branche |

## Ports et fournisseurs

- `Generateurs.GenerateurAvecEtat` est câblé vers trois fournisseurs (portable, JVM, JS) : c'est voulu, le registre choisit par mot-clé et par conditionnelle de lecture.
- `ProtocoleDeLoi`, `ProtocoleDeVariableTemporelle`, `ContratDEvaluation`, `ContratDeComparaison` sont fournis par auto-opti et par le code de l'appelant (`ChaineDOptimisation`), qui enrichit les registres.

## Traçabilité

Aucun `satisfies` : `auto_opti.sysreq` est écrit en parallèle. Aucun `domain-source` : `auto_opti.domain` est apparu pendant l'extraction (autre agent), non lu.

## Écarts relevés

### Dépendances
1. `com.hypirion/clj-xchart 0.2.0` déclarée dans `:deps`, utilisée seulement dans des blocs `(comment …)` de tests (`proba_dist/impl/{normal,exponential,exponential_integer,category}_test.cljc`). Reçue par tout consommateur.
2. `criterium/criterium 0.4.6` dans `:deps`, requise seulement par `test/clj/auto_opti/prng/impl/xoroshiro128_jvm_test.clj` (et un `comment` de `sample_test.cljc`). Devrait être dans un alias de test.
3. `cljc-long` requis directement (`prng/stateful.cljc`, `prng/impl/xoroshiro128.cljc`) mais non déclaré : il arrive par xoroshiro128 1.1.3, en version SNAPSHOT de 2017, qui apporte aussi clojurescript 1.9.946 et tools.namespace 0.2.11 en portée compile.
4. Malli : aucun require direct ; les schémas sont des données validées par auto-core (malli 0.20.0 transitive). Le `CLAUDE.md` la cite comme dépendance d'auto-opti.
5. shadow-cljs : 3.2.1 dans l'alias `:cljs-deps`, `^2.28.20` dans `package.json`, 3.5.15 installé dans `node_modules`.
6. Licence : CC BY-NC 4.0 (`LICENSE.md`, `pom.xml`) contre MIT (`package.json`).

### Espaces de noms morts ou mal placés
7. `auto-opti.iterative.descent` : `stochastic` lève une ex-info ; seul son test le requiert.
8. `auto-opti.proba-dist.impl.exponential-integer` : absent du registre, requis seulement par son test.
9. `auto-opti.prng.impl.test-suites` : code `clojure.test` dans `src/cljc`, donc livré aux consommateurs ; `test-basic-functionality` attend une map de fonctions (`make-generators`), forme qui n'existe que pour les tests.
10. `make-generators` (`xoroshiro128_jvm.clj`, `xoroshiro256_jvm.clj`) et `long->unit-float:alt` : utilisés par les tests seulement.
11. `auto-opti.rep` n'est appelé par personne dans `src` : le lien avec `::opti/rep-type` d'une évaluation est une convention.

### Agnosticisme et portabilité
12. `src/cljs` n'est pas dans `:paths` de `deps.edn` : `auto-opti.prng`, en ClojureScript, requiert `auto-opti.prng.impl.xoroshiro128-js`, introuvable pour un consommateur qui compile depuis un `:git/sha` (seul l'alias `:cljs-deps` du dépôt l'ajoute). Le `CLAUDE.md` dit aussi `src/cljc` seul sur `:paths`, alors que `src/clj` y est.
13. Les 17 lois kixi.stats ignorent le générateur reçu (`_prng` dans `registry.cljc`) et tirent par `kixi.stats.distribution/sample` sans graine : tirages non reproductibles et différents entre JVM et JS, contre la décision 2 (`design_decisions.org`) et l'aléa par graine de la conception cible.
14. `auto-opti.maths/long->unit-double` délègue à `xoroshiro128.core` : les fonctions mathématiques dépendent de la bibliothèque du générateur.
15. Le générateur `:built-in` (`rand`) n'a pas de graine, ne sait ni dupliquer ni réinitialiser, et son `rnd-int` rend un réel (`(+ a (mod (rand) (- b a)))`).
16. Graine par défaut fixe (`#uuid "54b9758a-…"`) : `routings/start` crée chaque loi de durée sans passer le générateur reçu, donc chaque opération a son propre générateur, tous sur la même graine par défaut ; la docstring dit « All distributions are using `prng` ».
17. `normal/rand-normal` appelle `opt-prng/jump` sur le générateur partagé à chaque tirage.

### Périmètre
18. `routings` : docstring « Jobshop data » et exemple « models jobshop data » ; le périmètre décidé est celui de gammes génériques.
19. Exécution distribuée et artefact d'expérience (`Automaton-conception-fr.md`) : non modélisés, projet d'accueil non décidé.
20. Pas d'adresse de graine (hachage parent/enfant, `fold_in`) ni de sous-flux sans état dans le code : seul `jump` existe.

### Consommateurs
21. Aucun consommateur n'épingle un commit de `origin/main` d'auto-opti : auto-js `main` → `ddd4c4e` (contenu par aucune branche), `js2` → `12dc1ad` ; auto-sim `simplify` → `fbcce94`, `wip` en `:local/root`, `main` sans auto-opti.
22. Les deux consommateurs requièrent des espaces de noms disparus : `auto-opti.dstb`, `auto-opti.tb`, `auto-opti.distribution`, `auto-opti.prng/xoroshiro128`. Passer au code actuel est un changement cassant pour eux.

### Défauts vus en passant (niveau 4)
23. `var_aggregated.cljc` : `default` appelle `(opt-tb-protocol/TimeBased tb-var)`, le protocole comme fonction, au lieu de `opt-tb-protocol/default`.
24. `crit_comp.cljc` : les `:params-schema` décrivent des clés non qualifiées (`:order`, `:weights`, `:crit-names`), le code lit `::opti/order`, etc.

## Observations
- Pas de cycle entre composants. `Lois` dépend de `Generateurs` (API) et des implémentations (protocole), `Generateurs` ne dépend pas de `Lois`.
- La CI ne lance pas `bb examples` ; `bp` le fait en local.
