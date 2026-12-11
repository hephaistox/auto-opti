# auto-opti — Écarts

Écarts relevés entre le code de la branche `comp-for-js-pb` et les exigences de `auto_opti.sysreq`, lors de la
rétro-spécification (issue #12). Aucun n'est corrigé : la décision de chaque correction se prend à la relecture (#14),
la correction elle-même à la mise en conformité (#15) ou dans une issue dédiée.

Chaque écart décrit l'existant relevé, sa source et l'exigence concernée. E-01 à E-24 viennent de l'extraction des
exigences (`sysreq-gaps.report`), E-25 et suivants de l'extraction de l'architecture (`architecture.notes.md`) et du
domaine (`domain-refactoring.report`). Les écarts marqués ✔ ont été reproduits (script ou lecture directe du code).

**Mise à jour 2026-12-11 (relecture #14).** Décisions qui touchent cette liste :
- **E-08, E-09** (gammes/routings) : sans objet pour auto-opti — les gammes sont parties dans auto-sim.
- **E-31** (convention des annuaires, « à trancher ») : tranchée — **option C** (construction → nil + avertissement ;
  refus détaillé par une fonction de validation dédiée), généralisée à tous les registres.
- **E-32** (eval-map ne vérifie pas le rep-type) : le type ne vit plus dans l'instance ; c'est la chaîne/transformation
  qui garantit la compatibilité, et `valid-rep` reste la fonction de validation (reçoit le type à côté).
- **E-33** (doublon `sample/erf` vs `maths.gamma/erf`) : suivi par l'issue #54.
- **E-36** (vocabulaire `model`/instance) : `ModeleDuProbleme` est une donnée opaque, gérée hors d'auto-opti ; le type
  sort de l'instance. La correction du code reste à faire (#15).
- **Marques « déduite »** du `.sysreq`, du `.domain` et du `.arch` : toutes validées. REQ-PRN-006, REQ-LOI-005,
  REQ-LOI-011 et REQ-CRI-010 ajoutent l'avertissement journalisé de l'option C ; REQ-LOI-020 et REQ-LOI-021 exigent
  l'exposition publique du résumé et de la valeur critique (E-37).

## Reproductibilité et portabilité

C'est la promesse centrale de la bibliothèque (même graine → mêmes tirages, en Clojure et en ClojureScript) ; ces
écarts la cassent.

| Id | Constat | Source | Exigence concernée |
|----|---------|--------|--------------------|
| E-02 ✔ | Les 16 lois tirées de kixi.stats ignorent le générateur reçu (`_prng`) et tirent sans graine : à graine fixée, une loi de Poisson rend 10, 8, 16 d'un lancement à l'autre ; les tirages diffèrent aussi entre JVM et JS. | `src/cljc/auto_opti/proba_dist/impl/kixi_stats.cljc:Kixi/draw`, `proba_dist/registry.cljc` | REQ-NFR-005, REQ-NFR-002, REQ-LOI-003 |
| E-08 ✔ | `routings/start` prend un générateur dès le démarrage. Décision (2026-12-08) : le générateur ne doit PAS être au démarrage ; il est fourni au moment du tirage — évaluation d'un temps de process (durée) et choix de gamme. `start` ne prend plus de générateur ; un modèle entièrement déterministe se tire sans graine. | `src/cljc/auto_opti/routings.cljc:start` | REQ-GAM-003 |
| E-10 ✔ | La loi normale fait sauter (2^64 pas) le générateur partagé à chaque tirage, entre les deux doubles de Box-Muller. | `src/cljc/auto_opti/proba_dist/impl/normal.cljc:rand-normal` | REQ-LOI-014 |
| E-19 | `infinity-integer` / `infinity-long` diffèrent entre clj et cljs. | `src/cljc/auto_opti/maths.cljc` | REQ-NFR-002, REQ-MAT-001 |
| E-25 ✔ | `src/cljs` n'est pas dans `:paths` de `deps.edn`, alors que `prng.cljc` requiert `auto-opti.prng.impl.xoroshiro128-js` en cljs : un consommateur ClojureScript qui dépend d'auto-opti par `:git/sha` ne compile pas. | `deps.edn:paths`, `src/cljc/auto_opti/prng.cljc` | REQ-NFR-001 |

## Anomalies

| Id | Constat | Source | Exigence concernée |
|----|---------|--------|--------------------|
| E-01 ✔ | Le générateur portable se dit thread-safe, mais la lecture puis le `swap!` ne sont pas atomiques : 8 threads × 20 000 tirages donnent 113 591 valeurs distinctes contre 159 986 en séquentiel. | `src/cljc/auto_opti/prng/stateful_wrapper.cljc:PrngStatefulImpl`, docstring de `prng/stateful.cljc` | REQ-NFR-008 |
| E-03 ✔ | Weibull : le registre appelle `(make-weibull shape scale)`, la fonction attend `[scale shape]` (moyenne de 0,95 au lieu de 10). | `src/cljc/auto_opti/proba_dist/registry.cljc:weibull`, `impl/kixi_stats.cljc:make-weibull` | REQ-LOI-001, REQ-LOI-007 |
| E-04 ✔ | Le générateur `:built-in` ne respecte pas le protocole : `rnd-int` / `rnd-double` rendent a + [0;1[, `jump` rend une suite paresseuse, `duplicate` / `reset` lèvent une exception ; la loi normale plante avec lui. Il n'a pas de graine. | `src/cljc/auto_opti/prng/impl/built_in.cljc` | REQ-PRN-011, 012, 019, 024 |
| E-05 ✔ | `IndexOutOfBounds` quand une mesure additive dépasse la capacité du stockage contigu. | `src/cljc/auto_opti/tb_var/impl/storage_strategy/contiguous.cljc:update-date` | REQ-VTB-011, REQ-VTB-012 |
| E-06 ✔ | `default` d'une variable agrégée appelle le protocole comme une fonction (`(opt-tb-protocol/TimeBased tb-var)`) et rend nil ; non testé. | `src/cljc/auto_opti/tb_var/impl/var_aggregated.cljc:default` | REQ-VTB-022 |
| E-07 | Monte-Carlo divise par `iterations + 1` au lieu de `iterations` ; le test fige 3,08 en intermédiaire pour 3,05 rendu. | `src/cljc/auto_opti/eval/montecarlo.cljc:eval` | REQ-EVA-006 |
| E-12 | `uniform-integer` : `maximum` rend b, qui est exclu des tirages ; le test fige ce comportement. | `src/cljc/auto_opti/proba_dist/impl/uniform_integer.cljc` | REQ-LOI-013 |
| E-15 | `:strict` traite une composante absente comme une égalité ; la non-comparabilité s'écrit `:nc` d'un côté, `:crit-nc` de l'autre (et nil ailleurs). | `src/cljc/auto_opti/crit_comp.cljc` | REQ-CRI-002, REQ-CRI-008 |
| E-18 | `interop-min-integer` vaut -2^31-1 au lieu de -2^31. | `src/cljc/auto_opti/maths.cljc:interop-min-integer` | REQ-MAT-002 |
| E-20 | `sample/median` lève une exception sur une collection vide (les autres statistiques rendent nil). | `src/cljc/auto_opti/sample.cljc:median` | REQ-ECH-004 |
| E-21 | Exponentielle : `log(0)` et taux nul non protégés. | `src/cljc/auto_opti/proba_dist/impl/exponential.cljc` | REQ-LOI-016 |
| E-34 | La loi catégorielle n'implémente pas vraiment le quantile ni la fonction de répartition. | `src/cljc/auto_opti/proba_dist/impl/category.cljc` | REQ-LOI-001 (déduite) |

## Contrats et annuaires

| Id | Constat | Source | Exigence concernée |
|----|---------|--------|--------------------|
| E-14 ✔ | Les `:params-schema` de crit-comp utilisent des clés non qualifiées (`:order`, `:weights`), le code lit `::opti/order`, `::opti/weights` : le schéma ne valide pas ce que le code consomme. | `src/cljc/auto_opti/crit_comp.cljc:default-registry` | REQ-CRI-009 |
| E-31 | Les cinq annuaires n'ont pas la même forme : clés qualifiées ou non ; un nom inconnu rend nil (générateurs, lois, comparateurs) ou `{:error :not-found}` (évaluations, représentations) ; les erreurs sont signalées de trois façons (nil, map d'erreur, exception). Tranché : option C, nil et avertissement, validation dédiée ; reste à aligner le code (#15). | `prng.cljc`, `proba_dist.cljc`, `crit_comp.cljc`, `eval.cljc`, `rep.cljc` | REQ-PRN-006, REQ-LOI-005, REQ-CRI-010 ; #29 |
| E-32 | `eval-map` ne vérifie jamais la représentation contre le `::opti/rep-type` déclaré par l'évaluation : `rep/valid-rep` n'est appelée nulle part. | `src/cljc/auto_opti/eval.cljc:eval-map`, `rep.cljc:valid-rep` | #29 (annuaire typé) |
| E-13 | La loi exponentielle entière est codée et testée mais absente du registre. | `src/cljc/auto_opti/proba_dist/impl/exponential_integer.cljc`, `registry.cljc` | REQ-LOI-007 |

## Code mort, dépendances et livraison

| Id | Constat | Source | Exigence concernée |
|----|---------|--------|--------------------|
| E-22 | criterium et clj-xchart sont des dépendances d'exécution (`:deps`), reçues par chaque consommateur, alors qu'ils ne servent qu'aux tests (clj-xchart seulement dans des blocs `comment`). | `deps.edn` | REQ-NFR-016 |
| E-26 ✔ | `cljc-long` est requise directement mais non déclarée : elle n'arrive que par xoroshiro128, en SNAPSHOT de 2017. `maths` dépend aussi de `xoroshiro128.core`. | `prng/stateful.cljc`, `prng/impl/xoroshiro128.cljc`, `maths.cljc` | REQ-NFR-016 |
| E-27 | `prng/impl/test_suites.cljc` (aide de test qui utilise `clojure.test`) est livré dans `src` ; `make-generators` ne sert qu'aux tests. | `src/cljc/auto_opti/prng/impl/test_suites.cljc` | REQ-NFR-016 |
| E-33 ✔ | Code mort ou doublons : `make-gamma-rate` jamais appelée ; `midrange` en trois variantes ; `sample/erf` double `maths.gamma/erf` ; `iterative.descent` en quarantaine (#26). | `proba_dist/impl/kixi_stats.cljc`, `sample.cljc`, `maths/gamma.cljc`, `iterative/descent.cljc` | — |
| E-29 ✔ | Versions de shadow-cljs incohérentes : 3.2.1 dans l'alias `:cljs-deps`, `^2.28.20` dans `package.json`. | `deps.edn`, `package.json` | — |
| E-23 ✔ | Licence : CC BY-NC 4.0 dans `LICENSE.md` et `pom.xml` (licence non conçue pour du code), MIT dans `package.json`. Décision : double licence AGPL-3.0 + commerciale (grille des licences Automaton, PR #24) ; les fichiers restent à aligner. | `LICENSE.md`, `pom.xml`, `package.json` | REQ-NFR-017 |

## Consommateurs

| Id | Constat | Source | Exigence concernée |
|----|---------|--------|--------------------|
| E-28 ✔ | Aucun consommateur n'épingle un commit de `origin/main`, et tous deux requièrent des espaces de noms qui n'existent plus (`auto-opti.dstb`, `auto-opti.tb`, `auto-opti.distribution`, `prng/xoroshiro128`). auto-js `main` épingle `ddd4c4e`, absent de toute branche d'auto-opti ; auto-js `js2` épingle `12dc1ad` ; auto-sim `simplify` épingle `fbcce94` (absent d'`origin/main`). Passer au code actuel sera un changement cassant. | `auto_js/deps.edn`, `auto_js/src/cljc/auto_js/sim/*.cljc`, `auto_sim/deps.edn` | #15 |

## Documentation et vocabulaire

| Id | Constat | Source | Exigence concernée |
|----|---------|--------|--------------------|
| E-09 ✔ | `routings` et son exemple parlent de « Jobshop data » ; le wiki le range sous « Industry ». Décision : gammes génériques, sans lien avec le job shop. | `src/cljc/auto_opti/routings.cljc`, `docs/examples/routings.org`, `docs/wiki/home.org` | REQ-GAM-001 ; #25 |
| E-11 | Docstring de `normal/make` (« exponential ») et messages de test faux. | `src/cljc/auto_opti/proba_dist/impl/normal.cljc:make` | REQ-LOI-014 |
| E-16 | Les tests `duplicate` et `reset` de `prng_test.cljc` n'appellent ni `duplicate` ni `reset`. | `test/cljc/auto_opti/prng_test.cljc` | REQ-PRN-016, REQ-PRN-017 |
| E-17 | Le wiki a dérivé du code : clés non qualifiées ou `::opti-prng`, résultats périmés, paires « uniformes » promises, `::opti/eval` au lieu de `::opti/eval-fn`. | `docs/wiki/*.org` | REQ-PRN-014, REQ-NFR-013 |
| E-24 | `CLAUDE.md` (`:paths`, exemples en `.clj`), README des exemples (« kixi JVM-only ») et `tasks.org` décrivent un état dépassé. | `CLAUDE.md`, `docs/examples/README.org`, `tasks.org` | REQ-NFR-004, REQ-NFR-013 |
| E-35 | Noms trompeurs : `duplicate` repart de la graine au lieu de copier l'état courant ; `:xoroshiro256-jvm` implémente xoshiro256+ ; `:worst` pour *worse* ; le wiki dit que crit-comp « compare deux solutions » alors qu'il compare des critères. | `prng/stateful.cljc`, `prng.cljc:prng-registry`, `crit_comp.cljc`, `docs/wiki/crit_comp.org` | REQ-PRN-016, REQ-CRI-001 |
| E-36 | Vocabulaire de la chaîne : `model` (code, wiki) n'est pas l'« instance indexée » de la conception ; `iterations` de Monte-Carlo sont des tirages, pas des réplications, et la réplication n'existe pas dans le code ; `home.org` place l'évaluation de critère après le critère. | `eval.cljc`, `eval/montecarlo.cljc`, `docs/wiki/home.org`, conception Automaton | #27, #30 |
| E-37 | Le résumé d'une loi (`summary`, `iqr`) et la valeur critique (`critical-value`) sont codés et testés, mais pas exposés par le namespace public `auto-opti.proba-dist`. | `src/cljc/auto_opti/proba_dist/distribution_protocol.cljc` | REQ-LOI-020, REQ-LOI-021 |
