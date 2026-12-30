# Eval

Evaluates a representation to calculate the associated solution. In `auto-opti` schema, it is where the model is mainly implemented as it describes how to calculate one solution.

The `eval` namespace returns a registry that should be enriched by the user.

## Quick start

```clojure
(require '[auto-opti.eval :as opti-eval]
         '[auto-opti :as-alias opti])

(def model
  {:radius 2 :iterations 10000})

(let [evaluate (opti-eval/eval-map :montecarlo-pi {} nil model)]
  [(opti-eval/valid-eval :montecarlo-pi {} nil model)
   (evaluate nil {::opti/seed #uuid "f045161f-7486-4c7d-825d-f3d148996069"})])
;; => [nil 3.1508]
```

This example uses the `:montecarlo-pi` evaluation to estimate π with the Monte-Carlo method: `iterations` points are drawn in the square, with the seed given in the context, the second parameter of `evaluate`. There is nothing to choose to estimate π, so its representation is `nil`.

## Usage

`eval-map` checks the parameters once and returns a function that evaluates a representation, with an optional context, into a solution. When the evaluation is unknown or its parameters are refused, `eval-map` returns `nil` and logs a warning; `valid-eval` returns the detailed reason, `nil` when everything is valid. The evaluation itself checks nothing, as it may be called millions of times with the same parameters: called without `eval-map`, a wrong parameter may throw.

Check the `::opti/doc` of each registry entry to read a full explanation.

### The context

The representation is what the optimization chooses. The context is what it does not: the conditions of the evaluation. It is an open map, where each evaluation reads what it needs.

- A deterministic evaluation, such as the decoding of a job shop, needs none: `(evaluate jobs)`.
- An evaluation which draws reads `:auto-opti/seed`: `(evaluate jobs {:auto-opti/seed seed})`. It can derive as many seeds as it has random variables, see [`auto-opti.seed/at-address`](prng.html).
- An evaluation may read other keys, for instance one seed for the demand and another one for the breakdowns, to change one without the other.

All the randomness of an evaluation comes from its context: the same representation and the same context give the same solution. To replicate an evaluation, give it a seed by replication, with [`auto-opti.seed/at-address`](prng.html). As the representation is not in the address, all representations are compared on the same draws:
```clojure
(require '[auto-opti.eval :as opti-eval]
         '[auto-opti.seed :as opti-seed]
         '[auto-opti :as-alias opti])

(def seed #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b")

(defn context
  [replication]
  {::opti/seed (opti-seed/at-address seed [:evaluation replication])})

(def evaluate
  (opti-eval/eval-map :montecarlo-pi {} nil {:radius 2 :iterations 1000}))

(def solutions
  (mapv (fn [replication] (evaluate nil (context replication)))
        (range 5)))

[(apply = solutions)
 (= (solutions 2) (evaluate nil (context 2)))]
;; ==> [false true]
```

The seed is not in the representation: an optimizer would look for the luckiest draws instead of the best solution.

### Follow and stop an evaluation

The `iterator-fn` is called at each iteration with the intermediate results. When it returns `false`, the evaluation stops and returns the solution reached so far. Any other value, `nil` included, lets it go on.

### Chain evaluations

`eval-chain` builds one evaluation from several, each one taking the solution of the one before as its representation. Here, a sequence of jobs is dated, then the schedule is turned into a number of late jobs:
```clojure
(require '[auto-opti.eval :as opti-eval]
         '[auto-opti :as-alias opti])

(def my-registry
  {:dating #::opti{:doc "End date of each job, one after the other"
                   :rep-type :sequence
                   :sol-type :schedule
                   :valid-pars (constantly nil)
                   :eval-fn (fn [_params _iterator-fn {:keys [durations]} jobs _context]
                              (zipmap jobs (reductions + (map durations jobs))))}
   :lateness #::opti{:doc "Number of jobs ending after their due date"
                     :rep-type :schedule
                     :sol-type :nb-late
                     :valid-pars (constantly nil)
                     :eval-fn (fn [_params _iterator-fn {:keys [due-dates]} schedule _context]
                                (count (filter (fn [[job end]] (> end (due-dates job))) schedule)))}})

(def dating #::opti{:eval-name :dating
                    :model {:durations {:a 3 :b 1 :c 2}}})

(def lateness #::opti{:eval-name :lateness
                      :model {:due-dates {:a 6 :b 1 :c 3}}})

(def evaluate (opti-eval/eval-chain my-registry [dating lateness]))

[(evaluate [:a :b :c])
 (evaluate [:b :c :a])
 (opti-eval/valid-eval-chain my-registry [lateness dating])]
;; ==> [2 0 {1 {:error :types-not-matching, :sol-type :nb-late, :rep-type :sequence}}]
```

When the types do not match, `eval-chain` returns `nil` and logs a warning; `valid-eval-chain` returns the reason, by position of the step. Each step is given the context, with its own seed derived from `:auto-opti/seed`, so the draws of one do not depend on how many the others make.

## Describe a new evalation

The description of an evaluation requires two functions, registered under `::opti/eval-fn` and `::opti/valid-pars`, with the type of the representation it takes, `::opti/rep-type`, and the one of the solution it returns, `::opti/sol-type`:
```clojure
(require '[auto-opti :as-alias opti])

(defn my-eval
  [_params _iterator-fn {:keys [radius iterations] :as _model} _rep {::opti/keys [seed] :as _context}]
  ;; returns the solution
  )

(defn my-valid-pars
  [_params _iterator-fn _model]
  ;; returns nil when valid, a map of errors otherwise
  )
```

Note that:

- `params` contains useful parameters for the evaluation. `auto-opti` has no constraint on it.
- `iterator-fn`, when given, is called at each iteration, and stops the evaluation when it returns `false`. Useful for rendering and UI, and for an endless evaluation.
- `model` is the description of the problem to solve, the indexed instance, known in advance: a user data that `auto-opti` carries without reading it, only the evaluation reads and validates it.
- `rep` is the description of the solution that will be evaluated. Contrary to model, the data in `rep` are not known in advance and are what the optimization are looking for. Consequently optimization algorithm will search `rep`.
- `context` is a map, or `nil`. Build every generator from its seeds, and nothing else, so that the evaluation can be replayed. An evaluation which draws nothing ignores it.
