(ns auto-opti.proba-dist
  "Probabilitisc distributions."
  (:refer-clojure :exclude [resolve])
  (:require
   [auto-core.log                              :as core-log]
   [auto-opti                                  :as-alias opti]
   [auto-opti.prng                             :as opt-prng]
   [auto-opti.proba-dist.distribution-protocol :as opt-distribution-prot]
   [auto-opti.proba-dist.impl.domain           :as opt-domain]
   [auto-opti.proba-dist.impl.factory          :as opt-distribution-factory]
   [auto-opti.proba-dist.impl.normal           :as opt-normal]
   [auto-opti.proba-dist.registry              :as opt-random-registry]))

(def distribution-registry "Returns the base registry." opt-random-registry/registry)

(defn valid-distribution
  "Check that the parameter map `params` builds a `distribution`.

  Returns `nil` when valid; otherwise a map describing the problem: `{:error :not-found :dstb-name dstb-name}` when
  the name is absent from the registry, `{:prng <problem>}` when no `prng` is given and `prng-name` and `seed` don't
  build one (see `auto-opti.prng/valid-prng`), or `{:error :out-of-domain :dstb-name dstb-name :params <errors>}` when the
  parameters are out of the domain of the distribution, the errors parameter by parameter: what was expected of each one
  refused. A distribution added to the registry has no `:params`, its domain not being known."
  [{::opti/keys [registry dstb-name prng seed prng-name]
    :as params}]
  (let [registry (or registry distribution-registry)
        dstb-name (or dstb-name :uniform)
        prng-params #::opti{:prng-name prng-name
                            :seed seed}]
    (cond
      (not (contains? registry dstb-name)) {:error :not-found
                                            :dstb-name dstb-name}
      (and (nil? prng) (opt-prng/valid-prng prng-params)) {:prng (opt-prng/valid-prng prng-params)}
      (nil? (opt-distribution-factory/build registry
                                            dstb-name
                                            (or prng (opt-prng/prng prng-params))
                                            params))
      (let [known? (identical? (get registry dstb-name) (get distribution-registry dstb-name))
            problems (when known? (opt-domain/problems dstb-name params))]
        (cond-> {:error :out-of-domain
                 :dstb-name dstb-name}
          problems (assoc :params problems))))))

(defn distribution
  "Returns a `distribution` created with the following parameters:

  If provided, the following parameters are used:
  * `registry` is where `dstb-name` will be searched for,
  * `dstb-name` is the name of the distribution, defaulted to `uniform`,
  * `prng` if not provided, a `prng` is created with name `prng-name` and `seed`,
  * `params` the parameters of that distribution, check `dstb-name` definition to know what parameters are necessary.,
  * `seed` if no `prng` is provided, it is built with `seed`,
  * `prng-name` the pseudo random number generator that is used to generate the distribution.

  Returns nil and logs a warning when `params` don't build a distribution, see `valid-distribution` for the detailed
  reason."
  [params]
  (cond
    (map? params) (let [{::opti/keys [registry dstb-name prng seed prng-name]} params
                        prng (or prng
                                 (opt-prng/prng #::opti{:prng-name prng-name
                                                        :seed seed}))]
                    (or (when prng
                          (opt-distribution-factory/build (or registry distribution-registry)
                                                          (or dstb-name :uniform)
                                                          prng
                                                          params))
                        (do
                          (core-log/warn-data
                           (valid-distribution params)
                           "distribution not built, see `auto-opti.proba-dist/valid-distribution`")
                          nil)))
    (number? params) params
    :else nil))

(defn draw
  "Returns a random value following the `distribution`."
  [distribution]
  (opt-distribution-prot/draw distribution))

(defn draws [distribution n] (repeatedly n #(opt-distribution-prot/draw distribution)))

(def minimum opt-distribution-prot/minimum)

(def maximum opt-distribution-prot/maximum)

(def quantile opt-distribution-prot/quantile)

(defn median
  "Returns the median of the distribution"
  [distribution]
  (opt-distribution-prot/median distribution))

(defn cumulative
  "Returns the cumulative probability before `p`"
  [this p]
  (opt-distribution-prot/cumulative this p))

(defn iqr
  "Returns the interquartile range of the `distribution`."
  [distribution]
  (opt-distribution-prot/iqr distribution))

(defn summary
  "Returns the 5-number summary of the `distribution` and its interquartile range, as a map with `:min`, `:q1`, `:median`, `:q3`, `:max` and `:iqr`."
  [distribution]
  (opt-distribution-prot/summary distribution))

(defn critical-value
  "Returns the critical value of the `distribution` at risk `alpha` (default `0.05`).

  `tails` is `:<>` for a two-tailed test (default, quantile `1 - alpha/2`), `:<` for a left-tailed test (quantile `alpha`) and `:>` for a right-tailed test (quantile `1 - alpha`)."
  ([distribution] (opt-distribution-prot/critical-value distribution))
  ([distribution alpha] (opt-distribution-prot/critical-value distribution alpha))
  ([distribution alpha tails] (opt-distribution-prot/critical-value distribution alpha tails)))

(defn normal-quantile
  "The quantile at `p` of the normal law of mean `location` and standard deviation `scale` (the standard one by
  default), the same as the one of its distribution, computed with no distribution nor generator (#99)."
  ([p] (normal-quantile 0 1 p))
  ([location scale p] (opt-normal/quantile location scale p)))

(defn normal-critical-value
  "The critical value of the standard normal law at risk `alpha` (default `0.05`), the same as [[critical-value]] of its
  distribution, computed with no distribution nor generator (#99): `1.96` at `0.05`, two-tailed. `tails` as in
  [[critical-value]]."
  ([] (normal-critical-value 0.05))
  ([alpha] (normal-critical-value alpha :<>))
  ([alpha tails] (normal-quantile (opt-distribution-prot/critical-probability alpha tails))))

(defn resolve
  "Turns a `distribution` into its actual value"
  [dstb]
  (if (number? dstb) dstb (draw dstb)))

