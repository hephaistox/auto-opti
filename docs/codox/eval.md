# Eval

Evaluates a representation to calculate the associated solution. In `auto-opti` schema, it is where the model is mainly implemented as it describes how to calculate one solution.

The `eval` namespace returns a registry that should be enriched by the user.

## Quick start

```clojure
(require '[auto-opti.eval :as opti-eval])

(def model
  {:radius 2 :iterations 10000})

(let [evaluate (opti-eval/eval-map :montecarlo-pi {} nil model)]
  [(opti-eval/valid-eval :montecarlo-pi {} nil model)
   (evaluate {:seed #uuid "f045161f-7486-4c7d-825d-f3d148996069"})])
;; => [nil 3.1508]
```

This example uses the `:montecarlo-pi` evaluation to estimate π with the Monte-Carlo method: `iterations` points are drawn in the square, with the seed found in the representation.

## Usage

`eval-map` checks the parameters once and returns a function that evaluates a representation into a solution. When the evaluation is unknown or its parameters are refused, `eval-map` returns `nil` and logs a warning; `valid-eval` returns the detailed reason, `nil` when everything is valid. The evaluation itself checks nothing, as it may be called millions of times with the same parameters: called without `eval-map`, a wrong parameter may throw.

Check the `::opti/doc` of each registry entry to read a full explanation.

## Describe a new evalation

The description of an evaluation requires two functions, registered under `::opti/eval-fn` and `::opti/valid-pars`:
```clojure
(defn my-eval
  [_params _iterator-fn {:keys [radius iterations] :as _model} {:keys [seed] :as _rep}]
  ;; returns the solution
  )

(defn my-valid-pars
  [_params _iterator-fn _model]
  ;; returns nil when valid, a map of errors otherwise
  )
```

Note that:

- `params` contains useful parameters for the evaluation. `auto-opti` has no constraint on it.
- When `iterator-fn` is a function called at each iteration. Useful for rendering and UI.
- `model` is the description of the problem to solve, known in advance: a user data that `auto-opti` carries without reading it, only the evaluation reads and validates it.
- `rep` is the description of the solution that will be evaluated. Contrary to model, the data in `rep` are not known in advance and are what the optimization are looking for. Consequently optimization algorithm will search `rep`.
