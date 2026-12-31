# Crit Eval

The `crit-eval` turns solutions into a criterion, it stands for criteria evaluation. When a solution depends on random draws, it is evaluated several times, each time with other draws: these are its replications. The criteria evaluation summarizes them into one criterion, that [crit-comp](crit_comp.html) compares.

## Quickstart

Name each criterion, and tell how to summarize it over the replications. `crit-eval-fn` creates the function turning their solutions into the named criteria:
```clojure
(require '[auto-opti.crit-eval :as opti-crit-eval]
         '[auto-opti :as-alias opti])

(def criteria
  (opti-crit-eval/crit-eval-fn
   #::opti{:crit-eval-name :components
           :components {:makespan #::opti{:crit-eval-name :mean}
                        :late-jobs #::opti{:crit-eval-name :max}}}))

(criteria [{:makespan 10 :late-jobs 0}
           {:makespan 12 :late-jobs 3}
           {:makespan 14 :late-jobs 1}])
;; ==> {:makespan 12 :late-jobs 3}
```

The names are the ones `crit-comp` compares, as the `:crit-name` of `:hierarchise`.

### A single criterion

With only one criterion, no name is needed: the result is a number. `:crit-fn` tells the criterion of one solution, the solution itself by default:
```clojure
(require '[auto-opti.crit-eval :as opti-crit-eval]
         '[auto-opti :as-alias opti])

(def criterion
  (opti-crit-eval/crit-eval-fn #::opti{:crit-eval-name :mean
                                       :crit-fn :makespan}))

(criterion [{:makespan 10} {:makespan 12} {:makespan 14}])
;; ==> 12
```

A single solution is given in a vector too: `(criterion [solution])`.

### Names other than the ones of the solution

`:crit-fn` also names the criteria, when the solution does not hold them as they are, or when one of its values gives several criteria:
```clojure
(require '[auto-opti.crit-eval :as opti-crit-eval]
         '[auto-opti :as-alias opti])

(def makespan-criteria
  (opti-crit-eval/crit-eval-fn
   #::opti{:crit-eval-name :components
           :crit-fn (fn [{:keys [makespan]}] {:usual-makespan makespan
                                              :worst-makespan makespan})
           :components {:usual-makespan #::opti{:crit-eval-name :mean}
                        :worst-makespan #::opti{:crit-eval-name :max}}}))

(makespan-criteria [{:makespan 10} {:makespan 12} {:makespan 14}])
;; ==> {:usual-makespan 12 :worst-makespan 14}
```

## Usage

### Choose the measure

The measure decides which solution is the best. Here, one solution always lasts 20, the other one 10 most of the time:
```clojure
(require '[auto-opti.crit-comp :as opti-crit]
         '[auto-opti.crit-eval :as opti-crit-eval]
         '[auto-opti :as-alias opti])

(def steady [20 20 20])
(def risky [10 10 31])

(def smaller-fn (opti-crit/crit-comp-fn #::opti{:crit-comp-name :smaller}))

(defn compare-by
  [pars]
  (let [criterion (opti-crit-eval/crit-eval-fn pars)]
    (smaller-fn (criterion steady) (criterion risky))))

[(compare-by #::opti{:crit-eval-name :mean})
 (compare-by #::opti{:crit-eval-name :max})
 (compare-by #::opti{:crit-eval-name :quantile :quantile 0.9})]
;; ==> [:worse :better :better]
```

The measures are:

- `:mean`, the mean,
- `:quantile`, the value below which the share `:quantile` of the replications lies, `0.9` for the 90% quantile,
- `:max`, the worst case when the smaller criterion is better, and `:min`, the one when the bigger is better,
- `:distribution`, all of them in a map, see below,
- `:components`, a measure for each component, see below.

### Several components

When the criterion of a solution is a map, each component is measured on its own, so the result suits `:hierarchise`, `:weighted-sum` and `:strict`. With `:components`, each one has its own measure, and the others are left out:
```clojure
(require '[auto-opti.crit-eval :as opti-crit-eval]
         '[auto-opti :as-alias opti])

(def replications [{:cost 10 :served 5} {:cost 20 :served 3}])

[((opti-crit-eval/crit-eval-fn #::opti{:crit-eval-name :mean}) replications)
 ((opti-crit-eval/crit-eval-fn #::opti{:crit-eval-name :components
                                       :components {:cost #::opti{:crit-eval-name :mean}
                                                    :served #::opti{:crit-eval-name :min}}})
  replications)]
;; ==> [{:cost 15 :served 4} {:cost 15 :served 3}]
```

### Distribution

`:distribution` keeps all the measures, to tell how robust a solution is: the mean, the standard deviation, the bounds, the quantiles named in `:quantiles`, and the confidence interval of the mean. `:hierarchise` compares them by their names:
```clojure
(require '[auto-opti.crit-comp :as opti-crit]
         '[auto-opti.crit-eval :as opti-crit-eval]
         '[auto-opti :as-alias opti])

(def distribution
  (opti-crit-eval/crit-eval-fn #::opti{:crit-eval-name :distribution
                                       :quantiles {:q90 0.9}}))

(def same-mean-then-steadier
  (opti-crit/crit-comp-fn #::opti{:crit-comp-name :hierarchise
                                  :order [#::opti{:crit-comp-name :smaller :crit-name :mean}
                                          #::opti{:crit-comp-name :smaller :crit-name :std-dev}]}))

[(select-keys (distribution [10 10 10]) [:mean :std-dev :min :max :q90])
 (same-mean-then-steadier (distribution [10 10 10]) (distribution [5 10 15]))]
;; ==> [{:mean 10.0 :std-dev 0.0 :min 10 :max 10 :q90 10.0} :better]
```

### Missing criteria

A replication without solution or without criterion leaves no criterion at all, `nil`: leaving it out would flatter a solution that sometimes fails. For a map, only the missing component is `nil`.

### Build your own registry

Enrich `default-registry` with your measures, and give it with `:registry`. `:f` receives the parameters, and returns the function turning the criteria of the replications into one:
```clojure
(require '[auto-opti.crit-eval :as opti-crit-eval]
         '[auto-opti.sample :as opti-sample]
         '[auto-opti :as-alias opti])

(def my-registry
  (assoc opti-crit-eval/default-registry
         :median
         {:doc "Median of the replications."
          :params-schema :map
          :f (fn [_] (partial opti-crit-eval/by-component opti-sample/median))}))

((opti-crit-eval/crit-eval-fn #::opti{:crit-eval-name :median
                                      :registry my-registry})
 [10 12 50])
;; ==> 12
```

`by-component` makes a measure of numbers suit maps too. When an evaluation is not built, `crit-eval-fn` returns `nil` and logs a warning, and `valid-crit-eval` tells why.
