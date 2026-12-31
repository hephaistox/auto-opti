(ns auto-opti.crit-eval
  "Criteria evaluation: turns the solutions of several replications into one criterion, that `auto-opti.crit-comp`
  compares.

  The criterion of a solution is a number, or a map of numbers by component. The replications of a solution are
  summarized by a measure: their mean, a quantile, their worst case, ... It is chosen by its name in a registry, that
  users may enrich."
  (:require
   [auto-core.log    :as core-log]
   [auto-core.schema :as core-schema]
   [auto-opti        :as-alias opti]
   [auto-opti.sample :as opt-sample]))

(def id "Malli schema to name a criteria evaluation." :keyword)

(def registry-schema
  "Malli schema for a criteria evaluation's registry. `:f` is called once with the parameters, and returns the function
  turning the criteria of the replications, at least one, into one criterion."
  [:map-of
   id
   [:map {:closed true}
    [:doc :string]
    [:params-schema :any]
    [:f [:function [:=> [:cat :any] :any]]]]])

(def ^:private share "Malli schema of the share of a quantile." [:and number? [:>= 0] [:<= 1]])

(defn by-component
  "The `measure`, a function of a collection of numbers, of the criteria `crits`. When they are maps, each component is
  measured on its own. `nil` for a criterion, or a component, that one of the `crits` misses."
  [measure crits]
  (cond
    (every? number? crits) (measure crits)
    (every? map? crits) (into {}
                              (map (fn [k] [k (by-component measure (map #(get % k) crits))]))
                              (distinct (mapcat keys crits)))))

(defn- distribution
  "The measures of the numbers `values`, with one for each of the `quantiles`, a share by name."
  [quantiles values]
  (merge (update-vals quantiles #(opt-sample/quantile values %))
         (opt-sample/aggregate values)
         {:min (reduce min values)
          :max (reduce max values)}))

(declare crit-eval-fn)

(defn- component-pars
  "The parameters `pars` of a component, looked up in `registry` unless they give their own."
  [registry pars]
  (merge {::opti/registry registry} pars))

(def default-registry
  "By default, the registry contains the most common measures. See map's keys for their names, and check `:doc` in submap
  to have a more detailed description."
  {:mean {:doc "Mean of the replications."
          :params-schema :map
          :f (fn [_] (partial by-component opt-sample/average))}
   :quantile
   {:doc "Quantile of the replications, of share `:auto-opti/quantile`, `0.9` for the 90% one."
    :params-schema [:map [::opti/quantile share]]
    :f (fn [{::opti/keys [quantile]}] (partial by-component #(opt-sample/quantile % quantile)))}
   :max {:doc
         "Greatest value of the replications: the worst case when the smaller criterion is better."
         :params-schema :map
         :f (fn [_] (partial by-component #(reduce max %)))}
   :min {:doc
         "Smallest value of the replications: the worst case when the bigger criterion is better."
         :params-schema :map
         :f (fn [_] (partial by-component #(reduce min %)))}
   :distribution
   {:doc
    "All the measures in a map: `:mean`, `:std-dev`, `:min`, `:max`, the quantiles named in `:auto-opti/quantiles`,
  `:median` and `:q90` by default, and the number of replications and the confidence interval of
  `auto-opti.sample/aggregate`."
    :params-schema [:map
                    [::opti/quantiles {:optional true}
                     [:map-of :keyword share]]]
    :f (fn [{::opti/keys [quantiles]
             :or {quantiles {:median 0.5
                             :q90 0.9}}}]
         (partial by-component (partial distribution quantiles)))}
   :components
   {:doc
    "A measure for each component, the parameters of its own evaluation by name in
  `:auto-opti/components`. The components without measure are left out."
    :params-schema [:map [::opti/components [:map-of :keyword :map]]]
    :f (fn [{::opti/keys [registry components]}]
         (let [evaluations (update-vals components #(crit-eval-fn (component-pars registry %)))]
           (fn [crits]
             (when (every? map? crits)
               (into {}
                     (map (fn [[k evaluate]] [k (evaluate (map #(get % k) crits))]))
                     evaluations)))))}})

(defn valid-crit-eval
  "Check that `crit-eval-pars` builds a criteria evaluation.

  Returns `nil` when valid; otherwise a map describing the problem:

  * `{:error :not-found :crit-eval-name crit-eval-name}` when the name is absent from the registry,
  * `{:error :crit-fn-wrong :crit-eval-name crit-eval-name}` when `:auto-opti/crit-fn` is not a function,
  * `{:crit-eval-name crit-eval-name :params <errors>}` when the parameters don't match the `:params-schema` of the
    evaluation, the errors field by field,
  * `{:crit-eval-name :components :components {k <problem>}}` when the evaluations of the components `k` are not valid."
  [{::opti/keys [registry crit-eval-name crit-fn components]
    :as crit-eval-pars}]
  (let [{:keys [params-schema]
         :as evaluation}
        (get (or registry default-registry) crit-eval-name)
        errors (when params-schema
                 (core-schema/validate-data-humanize params-schema crit-eval-pars))]
    (cond
      (nil? evaluation) {:error :not-found
                         :crit-eval-name crit-eval-name}
      (not (or (nil? crit-fn) (ifn? crit-fn))) {:error :crit-fn-wrong
                                                :crit-eval-name crit-eval-name}
      errors {:crit-eval-name crit-eval-name
              :params errors}
      (= :components crit-eval-name)
      (when-let [errors (->> components
                             (keep (fn [[k pars]]
                                     (when-let [error (valid-crit-eval (component-pars registry
                                                                                       pars))]
                                       [k error])))
                             (into {})
                             not-empty)]
        {:crit-eval-name crit-eval-name
         :components errors}))))

(defn crit-eval-fn
  "Build a criteria evaluation from its parameters:

  * `:auto-opti/crit-eval-name`, the measure, in `:auto-opti/registry`, [[default-registry]] by default,
  * `:auto-opti/crit-fn`, the criterion of one solution, the solution itself by default,
  * and the ones of the measure.

  Returns a function of the solutions of the replications, a collection, returning their criterion: `nil` without
  solution, or when one of them has no criterion, as leaving a failed replication out would flatter the others.
  Returns nil and logs a warning when the evaluation is not built, see [[valid-crit-eval]]."
  [{::opti/keys [registry crit-eval-name crit-fn]
    :as crit-eval-pars}]
  (if-let [error (valid-crit-eval crit-eval-pars)]
    (do (core-log/warn-data
         error
         "criteria evaluation not built, see `auto-opti.crit-eval/valid-crit-eval`")
        nil)
    (let [crit-fn (or crit-fn identity)
          measure ((get-in (or registry default-registry) [crit-eval-name :f]) crit-eval-pars)]
      (fn [solutions]
        (let [crits (mapv #(when (some? %) (crit-fn %)) solutions)]
          (when (and (seq crits) (every? some? crits)) (measure crits)))))))
