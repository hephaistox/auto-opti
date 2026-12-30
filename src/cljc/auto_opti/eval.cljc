(ns auto-opti.eval
  "Optimisation evalutions. This namespace contains some simple evalutions for test and demo purposes.

  It contains also a `registry` mechanism that users should enrich.

  An evaluation turns a representation, what the optimization is looking for, into a solution. It may be given a context,
  the conditions of the evaluation, which the optimization does not choose: first of all `:auto-opti/seed`, where all its
  randomness comes from. The same representation and the same context give the same solution, and solutions evaluated with
  the same seed are compared on the same draws (see `auto-opti.seed/at-address`). A deterministic evaluation needs none."
  (:refer-clojure :exclude [eval])
  (:require
   [auto-core.log             :as core-log]
   [auto-opti                 :as-alias opti]
   [auto-opti.eval.montecarlo :as opt-montecarlo]
   [auto-opti.seed            :as opt-seed]))

(def id "Malli schema to name an evalution" :keyword)

(def registry-schema
  "Malli schema for an evaluation's registry. For each evaluation:

  * `:auto-opti/rep-type`, the type of the representation it takes, and `:auto-opti/sol-type`, the one of the solution it
    returns: an evaluation follows another in a chain when it takes what the other returns, see [[eval-chain]],
  * `:auto-opti/valid-pars`, called once when building with `params`, `iterator-fn` and `model`, returns `nil` when they
    are valid, a map of errors otherwise,
  * `:auto-opti/eval-fn`, called with `params`, `iterator-fn`, `model`, the representation and the context, a map or `nil`,
    returns the solution. When it draws, it is with generators built from the seeds of the context only."
  [:map-of
   id
   [:map {:closed true}
    [::opti/doc :string]
    [::opti/rep-type :keyword]
    [::opti/sol-type :keyword]
    [::opti/valid-pars fn?]
    [::opti/eval-fn fn?]]])

(def registry
  "Registry of evaluations.

  In that map, check keywords for eval names, and `:auto-opti/doc` for their description."
  {:montecarlo-pi
   #::opti{:doc
           "`x` and `y` are drawn in an uniform distribution in `[-radius;radius]` interval.

  * So the points at coordinatess (x,y) are in a square of edge `2*radius` and surface `4*radius*radius`.
  * A point is in the circle where its distance from the center of the circle - the origin - is less that radius. This distance is (square root of x2 + y2)

  * So, if we assume the distribution is perfect, the distribution between the circle and the square are based on their surface:
      * square: total number of drawns -> 4*radius*radius
      * circle: number of drawns with distance less than radius from the origin -> π*radius*radius

  So dividing the total number of drawns regarding the numbers in the circle, we have:

  * (nb-in / nb-total) = (/ π*radius*radius 4*radius*radius) = π/4
  * π = 4*(nb-in/nb-total)"
           :rep-type :none
           :sol-type :pi-estimate
           :valid-pars opt-montecarlo/valid-pars
           :eval-fn opt-montecarlo/eval}})

(defn valid-eval
  "Check that the evaluation `kw` can be built with `params`, `iterator-fn` and `model`.

  Returns `nil` when valid; otherwise `{:error :not-found :kw kw}` when `kw` is absent from the registry, or the
  errors of the evaluation's `valid-pars`, field by field."
  ([kw params iterator-fn model] (valid-eval kw registry params iterator-fn model))
  ([kw registry params iterator-fn model]
   (if-let [valid-pars (get-in registry [kw ::opti/valid-pars])]
     (valid-pars params iterator-fn model)
     {:error :not-found
      :kw kw})))

(defn eval-map
  "Build the evaluation `kw`.

  * `params` are its settings, and `model` the problem to solve, the same for all representations: the evaluation only
    reads them,
  * `iterator-fn`, `nil` or a function, is called by the evaluation at each of its iterations with its intermediate
    results. When it returns `false`, and only then, the evaluation stops and returns the solution reached so far: it is
    the only way to have one from an endless evaluation.

  Returns a function of the representation, and optionally of the context, returning the solution. The context is an open
  map, given to the evaluation as it is: `:auto-opti/seed` for an evaluation which draws, and what else it documents.
  Returns nil and logs a warning when the evaluation is not built, see `valid-eval`."
  ([kw params iterator-fn model] (eval-map kw registry params iterator-fn model))
  ([kw registry params iterator-fn model]
   (if-let [err (valid-eval kw registry params iterator-fn model)]
     (do (core-log/warn-data err "evaluation not built, see `auto-opti.eval/valid-eval`") nil)
     (let [eval-fn (get-in registry [kw ::opti/eval-fn])]
       (fn
         ([rep] (eval-fn params iterator-fn model rep nil))
         ([rep context] (eval-fn params iterator-fn model rep context)))))))

(defn valid-eval-chain
  "Check that the evaluations `steps` can be chained, see [[eval-chain]].

  Returns `nil` when valid; otherwise `{:error :no-step}`, or the error of each refused step by its position from 0: the
  one of [[valid-eval]], or `{:error :types-not-matching}` with the `:sol-type` returned by the step before and the
  `:rep-type` this one takes."
  ([steps] (valid-eval-chain registry steps))
  ([registry steps]
   (let [type-of (fn [step type-kw] (get-in registry [(::opti/eval-name step) type-kw]))
         step-error (fn [former
                         {::opti/keys [eval-name params iterator-fn model]
                          :as step}]
                      (or (valid-eval eval-name registry params iterator-fn model)
                          (let [sol-type (when former (type-of former ::opti/sol-type))
                                rep-type (type-of step ::opti/rep-type)]
                            (when (and sol-type (not= sol-type rep-type))
                              {:error :types-not-matching
                               :sol-type sol-type
                               :rep-type rep-type}))))]
     (if (empty? steps)
       {:error :no-step}
       (->> (map step-error (cons nil steps) steps)
            (keep-indexed (fn [i error] (when error [i error])))
            (into {})
            not-empty)))))

(defn eval-chain
  "Build one evaluation from several, each one taking as its representation the solution of the one before.

  `steps` are maps, with `:auto-opti/eval-name`, the name in the registry, and `:auto-opti/params`,
  `:auto-opti/iterator-fn` and `:auto-opti/model`, as in [[eval-map]].

  Returns a function of the representation, and optionally of the context, as [[eval-map]]. Each step is given the context,
  where `:auto-opti/seed`, if any, is replaced for the step `i`, from 0, by its child `i`: the draws of a step do not
  depend on how many the others make. A step without solution, `nil`, ends the
  chain, without solution.
  Returns nil and logs a warning when the chain is not built, see [[valid-eval-chain]]."
  ([steps] (eval-chain registry steps))
  ([registry steps]
   (if-let [err (valid-eval-chain registry steps)]
     (do (core-log/warn-data err "evaluations not chained, see `auto-opti.eval/valid-eval-chain`")
         nil)
     (let [evaluations (mapv (fn [{::opti/keys [eval-name params iterator-fn model]}]
                               (eval-map eval-name registry params iterator-fn model))
                             steps)]
       (fn evaluate-chain
         ([rep] (evaluate-chain rep nil))
         ([rep
           {::opti/keys [seed]
            :as context}]
          (reduce-kv (fn [rep i evaluate]
                       (let [solution (evaluate rep
                                                (cond-> context
                                                  seed (assoc ::opti/seed
                                                              (opt-seed/child seed i))))]
                         (if (nil? solution) (reduced nil) solution)))
                     rep
                     evaluations)))))))
