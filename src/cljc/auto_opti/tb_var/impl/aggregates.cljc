(ns auto-opti.tb-var.impl.aggregates
  "Aggregates defines how an `aggregator` will be able to turn a `bucket` into a `bucket-aggregate`.
  It is a list of `aggregate` automatically sorted with their `start-bucket`.
  This list is used by a `aggregator-item` to create the `aggregator`.

  See the [[aggregator]] function, for details about the aggregation rules."
  {:no-doc true}
  (:require
   [auto-core.log                         :as core-log]
   [auto-core.schema                      :as core-schema]
   [auto-opti                             :as-alias opti]
   [auto-opti.tb-var.impl.aggregate       :as opt-tb-aggregate]
   [auto-opti.tb-var.impl.aggregator-item :as opt-tb-aggregator-item]))

(defn- sort-start-bucket
  "Sort the `aggregates` with their `start-bucket`."
  [aggregates]
  (->> aggregates
       (sort-by ::opti/start-bucket)))

(defn- set-end-bucket
  "Set the `end-bucket` of an `aggregate` knowing the following `aggregate` in the order in `aggregtes`."
  [aggregates]
  (->> (interleave aggregates (conj (vec (rest aggregates)) nil))
       (partition-all 2)
       (mapv (fn [[aggregate next-aggregate]]
               (opt-tb-aggregate/set-end-bucket aggregate next-aggregate)))))

(defn validate
  "Returns `nil` if `aggregates` is valid; otherwise the errors of the schema, or
  `{:error :empty-aggregate :aggregate aggregate}` when an aggregate ends before its `start-bucket` or at it, or
  `{:error :overlapping-aggregates :aggregates [aggregate next-aggregate]}` when an aggregate ends after the start of
  the next one."
  [aggregates]
  (or (core-schema/validate-data-humanize [:maybe [:sequential opt-tb-aggregate/schema]] aggregates)
      (let [aggregates (-> aggregates
                           sort-start-bucket
                           set-end-bucket)]
        (some (fn [[{::opti/keys [start-bucket end-bucket]
                     :as aggregate}
                    {next-start-bucket ::opti/start-bucket
                     :as next-aggregate}]]
                (cond
                  (nil? end-bucket) nil
                  (<= end-bucket start-bucket) {:error :empty-aggregate
                                                :aggregate aggregate}
                  (and next-start-bucket (> end-bucket next-start-bucket))
                  {:error :overlapping-aggregates
                   :aggregates [aggregate next-aggregate]}))
              (partition-all 2 1 aggregates)))))

(defn default-start-bucket-of-first-aggregate
  [aggregates]
  (-> aggregates
      (update 0
              (fn [{::opti/keys [start-bucket]
                    :as aggregate}]
                (cond-> aggregate
                  (nil? start-bucket) (assoc ::opti/start-bucket 0))))))

(defn make-aggregator
  "Creates the `aggregator` based on the `aggregates`.

  * The `aggregates` will be sorted with their `start-bucket`.
  * Default values will be added.
  * If the `end-bucket` of an aggregate is nil, it is defaulted to the `start-bucket` of the next one.

  Then, for the first `aggregate`:

  * `start-bucket-aggregate` starts to `0`.
  * `end-bucket-aggregate` is calculated based on `step` and `start-bucket-aggregate`.

  For next `aggregate`s:

  * the `start-bucket-aggregate` is the `end-bucket-aggregate` of the previous `aggregate`.
  * `end-bucket-aggregate` is calculated in the same way, except for the last one that my be `nil` if no end is defined.

  Returns nil and logs a warning when the `aggregates` are refused, see [[validate]]."
  [aggregates]
  (if-let [error (validate aggregates)]
    (do (core-log/warn-data error
                            "aggregator not built, see `auto-opti.tb-var/validate-aggregates`")
        nil)
    (->> aggregates
         sort-start-bucket
         (mapv opt-tb-aggregate/default)
         set-end-bucket
         (reduce (fn [[start-bucket-aggregate translations] aggregate]
                   (let [aggregator-item (opt-tb-aggregator-item/build start-bucket-aggregate
                                                                       aggregate)
                         {::opti/keys [end-bucket-aggregate]} aggregator-item]
                     [end-bucket-aggregate (conj translations aggregator-item)]))
                 [0 []])
         second)))
