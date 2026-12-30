(ns auto-opti.tb-var.impl.var-aggregated
  "A `tb-var` storing data through an aggregator.

  Note that the storage strategy and the way values are aggregated is the repsonsability of the `tb-var`."
  {:no-doc true}
  (:require
   [auto-opti.tb-var.impl.aggregator :as opt-tb-aggregator]
   [auto-opti.tb-var.protocol        :as opt-tb-protocol]))

(defn- bucket-by-bucket
  "The pair of the sum of the values at each bucket of `[from;to[` and of the number of buckets with a value."
  [tb-var from to]
  (loop [bucket from
         sum 0
         nb 0]
    (if (< bucket to)
      (let [value (opt-tb-protocol/get-measure tb-var bucket)]
        (if (nil? value) (recur (inc bucket) sum nb) (recur (inc bucket) (+ sum value) (inc nb))))
      [sum nb])))

(defrecord TbVarAggregated [tb-var aggregator]
  opt-tb-protocol/TimeBased
    (default [_] (opt-tb-protocol/default tb-var))
    (get-measure [_ bucket]
      (when-let [bucket-aggregate (opt-tb-aggregator/bucket-aggregate aggregator bucket)]
        (opt-tb-protocol/get-measure tb-var bucket-aggregate)))
    (get-measures [_ buckets]
      (->> (opt-tb-aggregator/bucket-aggregates aggregator buckets)
           (opt-tb-protocol/get-measures tb-var)))
    (measure [this bucket value]
      (if-let [bucket-aggregate (opt-tb-aggregator/bucket-aggregate aggregator bucket)]
        (TbVarAggregated. (opt-tb-protocol/measure tb-var bucket-aggregate value) aggregator)
        this))
  opt-tb-protocol/OverPeriod
    ;; Neither the stays nor the total are known: the measures of an aggregate are not told apart
    (stays [_ _from _to] nil)
    (total [_ _from _to] nil)
    ;; For the same reason, a running total starts again at the beginning of the aggregate where `from` is
    (offset [_ from]
      (when-let [bucket-aggregate (opt-tb-aggregator/first-bucket-aggregate aggregator from)]
        (opt-tb-protocol/offset tb-var bucket-aggregate)))
    (values-sum [this from to] (bucket-by-bucket this from to)))

(defn make [time-based aggregator] (->TbVarAggregated time-based aggregator))
