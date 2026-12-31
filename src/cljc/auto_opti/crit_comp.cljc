(ns auto-opti.crit-comp
  "Use criteria comparator to compare two solutions."
  (:require
   [auto-core.log                :as core-log]
   [auto-core.schema             :as core-schema]
   [auto-opti                    :as-alias opti]
   [auto-opti.maths.weighted-sum :as opt-weighted-sum]))

(defn- cmp
  [crit1 crit2]
  (when (and (some? crit1) (some? crit2))
    (let [res (compare crit1 crit2)]
      (cond
        (zero? res) :equal
        (neg? res) :better
        :else :worse))))

(def id "Malli schema to name a criteria comparison." :keyword)

(def registry-schema
  "Malli schema for a criteria comparison's registry."
  [:map-of
   id
   [:map {:closed true}
    [:doc :string]
    [:params-schema :any]
    [:f [:function [:=> [:cat :any] :any]]]]])

(declare crit-comp-fn)

(def default-registry
  "By default, the registry contains most common implementations. See map's keys for their names, and check `:doc` in submap to have a more detailed description."
  {:hierarchise {:doc "Hierarchise the criteria, as defined in order."
                 :params-schema [:map [::opti/order [:vector :map]]]
                 :f (fn [{::opti/keys [order]}]
                      (let [order (mapv (juxt crit-comp-fn ::opti/crit-name) order)]
                        (fn [crit1 crit2]
                          (loop [[[crit-comp-fn crit-name] & rorder] order]
                            (when crit-comp-fn
                              (let [res (crit-comp-fn (get crit1 crit-name) (get crit2 crit-name))]
                                (if (and (seq rorder) (= :equal res)) (recur rorder) res)))))))}
   :weighted-sum
   {:doc "Weighted sum of criteria. Not comparable, `:nc`, when a weighted criterion is missing."
    :params-schema [:map [::opti/weights [:map-of :keyword [:maybe number?]]]]
    :f (fn [{::opti/keys [weights]}]
         (let [weights (into {} (remove (fn [[_ v]] (or (nil? v) (zero? v)))) weights)
               complete? (fn [crit] (every? #(some? (get crit %)) (keys weights)))]
           (fn [crit1 crit2]
             (if (and (complete? crit1) (complete? crit2))
               (let [c (compare (opt-weighted-sum/weighted-sum weights crit1)
                                (opt-weighted-sum/weighted-sum weights crit2))]
                 (cond
                   (zero? c) :equal
                   (pos? c) :worse
                   (neg? c) :better))
               :nc))))}
   :smaller {:doc "The smaller criteria is the smaller one according to `compare` function."
             :params-schema :map
             :f (fn [_]
                  (fn [crit1 crit2]
                    (if (and (some? crit1) (some? crit2))
                      (let [c (compare crit1 crit2)]
                        (cond
                          (zero? c) :equal
                          (pos? c) :worse
                          (neg? c) :better))
                      :nc)))}
   :bigger {:doc "The bigger criteria is the bigger one according to `compare` function."
            :params-schema :map
            :f (fn [_]
                 (fn [crit1 crit2]
                   (if (and (some? crit1) (some? crit2))
                     (let [c (compare crit1 crit2)]
                       (cond
                         (zero? c) :equal
                         (pos? c) :better
                         (neg? c) :worse))
                     :nc)))}
   :strict {:doc "Strict comparison of multi criteria."
            :params-schema [:map [::opti/crit-names [:vector :keyword]]]
            :f (fn [{::opti/keys [crit-names]}]
                 (fn [crit1 crit2]
                   (let [res (map (fn [k] (cmp (get crit1 k) (get crit2 k))) crit-names)
                         {:keys [worse better]
                          :or {worse 0
                               better 0}}
                         (frequencies res)]
                     (cond
                       (some nil? res) :nc
                       (and (zero? worse) (zero? better)) :equal
                       (zero? worse) :better
                       (zero? better) :worse
                       :else :nc))))}})

(defn valid-crit-comp
  "Check that `crit-comp-pars` builds a comparator.

  Returns `nil` when valid; otherwise a map describing the problem:

  * `{:error :not-found :crit-comp-name crit-comp-name}` when the name is absent from the registry,
  * `{:crit-comp-name crit-comp-name :params <errors>}` when the parameters don't match the `:params-schema` of the
    comparator, the errors field by field,
  * `{:crit-comp-name :hierarchise :order {i <problem>}}` when the comparators of `order` at the positions `i` are not
    valid."
  [{::opti/keys [registry crit-comp-name order]
    :as crit-comp-pars}]
  (if-let [{:keys [params-schema]} (get (or registry default-registry) crit-comp-name)]
    (if-let [errors (when params-schema
                      (core-schema/validate-data-humanize params-schema crit-comp-pars))]
      {:crit-comp-name crit-comp-name
       :params errors}
      (when (= :hierarchise crit-comp-name)
        (when-let [errors (->> order
                               (map-indexed (fn [i pars]
                                              (when-let [error (valid-crit-comp pars)] [i error])))
                               (into {})
                               not-empty)]
          {:crit-comp-name crit-comp-name
           :order errors})))
    {:error :not-found
     :crit-comp-name crit-comp-name}))

(defn crit-comp-fn
  "Build a `comparator` with a registry and a `crit-comp-name` and return a ready to use function.

  Returns nil and logs a warning when the comparator is not built, see `valid-crit-comp`."
  [{::opti/keys [registry crit-comp-name]
    :as crit-comp-pars}]
  (if-let [error (valid-crit-comp crit-comp-pars)]
    (do (core-log/warn-data error "comparator not built, see `auto-opti.crit-comp/valid-crit-comp`")
        nil)
    ((get-in (or registry default-registry) [crit-comp-name :f]) crit-comp-pars)))
