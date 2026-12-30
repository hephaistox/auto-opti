(ns auto-opti.eval.montecarlo
  "Evaluate an approximation of `π` with the montecarlo method, the darts and the estimator of `auto-opti.problems.montecarlo`."
  {:no-doc true}
  (:refer-clojure :exclude [eval])
  (:require
   [auto-core.log                 :as core-log]
   [auto-core.schema              :as opt-schema]
   [auto-opti                     :as-alias opti]
   [auto-opti.prng                :as opt-prng]
   [auto-opti.problems.montecarlo :as opt-mc]
   [auto-opti.sample              :as opt-sample]))

(defn eval
  "Draws `iterations` darts in the square `[-radius;radius[²` with one generator built from the seed of the context, and returns the
  estimation of `π`, `4 × nb-in / iterations`, `nb-in` being the darts in the disk of radius `radius` (see
  `auto-opti.problems.montecarlo`). `nil` without a draw. There is nothing to choose to estimate `π`: the representation
  is not read.

  The model is not checked here: [[valid-pars]] does, called by `auto-opti.eval/eval-map` before building.

  `iterations` is the number of points drawn in this one evaluation: they are draws, not replications.

  `iterator-fn`, optional, is called before each draw and after the last one with `:nb-in`, `:it`, the draws
  done, `:intermediate-criteria`, the estimation so far, and `:iterations`. When it returns `false`, no more dart is drawn."
  [_params
   iterator-fn
   {:keys [radius iterations]
    :as _model}
   _rep
   {::opti/keys [seed]
    :as _context}]
  (when (nil? seed)
    (core-log/warn-data {:eval-name :montecarlo-pi}
                        "no `:auto-opti/seed` in the context: every evaluation has the same draws"))
  (let [prng (opt-prng/prng #::opti{:seed seed})
        radius (double radius)
        -radius (- radius)]
    (loop [it 0
           nb-in 0]
      (let [stop? (when iterator-fn
                    (false? (iterator-fn {:nb-in nb-in
                                          :it it
                                          :intermediate-criteria
                                          (when (pos? it)
                                            (:mean (opt-mc/estimate nb-in it opt-sample/z-95)))
                                          :iterations iterations})))]
        (if (and (< it iterations) (not stop?))
          (recur (inc it) (if (opt-mc/draw-in? prng -radius radius) (inc nb-in) nb-in))
          (when (pos? it) (:mean (opt-mc/estimate nb-in it opt-sample/z-95))))))))

(def mc-model-schema [:map [:radius :int] [:iterations :int]])

(defn valid-pars
  "Returns `nil` if valid, a `map` if errors are found."
  [_params _iterator-fn model]
  (let [mv (opt-schema/validate-data-humanize mc-model-schema model)]
    (cond-> nil
      mv (assoc :model mv))))

