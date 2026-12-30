(ns auto-opti.tb-var.impl.var-latest
  "A `tb-var` that stores a measure `m` done at bucket `b` that is true for all subsequent buckets after `b` unless a new measure is done, at a later `bucket`.

  * Each update of an already existing value is overwritten.
  * The get-measure is returning the value at bucket `b` or the value at the earlier non nil date (as this latest is still available according to this time based).
  * The values can be whatever, as no operation is done on it.

  For instance, a stock level is such, since a new stock level will be recorded at that moment.
  Note that the order of the measures is not significant."
  {:no-doc true}
  (:require
   [auto-opti.tb-var.impl.storage-strategy :as opt-tb-ss]
   [auto-opti.tb-var.protocol              :as opt-tb-protocol]))

(defrecord TbVarLatest [storage default-value]
  opt-tb-protocol/TimeBased
    (default [_] default-value)
    (get-measure [_ bucket]
      (if-let [val (opt-tb-ss/get-before storage bucket)]
        val
        default-value))
    (get-measures [this buckets] (mapv (fn [v] (opt-tb-protocol/get-measure this v)) buckets))
    (measure [_ bucket data]
      (TbVarLatest. (opt-tb-ss/assoc-date storage bucket data) default-value))
  opt-tb-protocol/OverPeriod
    (stays [this from to]
      (opt-tb-ss/stays storage from to (opt-tb-protocol/get-measure this (dec from))))
    (offset [_ _from] nil)
    ;; A level counts as long as it lasts
    (total [this from to]
      (let [[sum nb] (opt-tb-protocol/values-sum this from to)] (when (pos? nb) sum)))
    (values-sum [this from to]
      (opt-tb-ss/sum-lasting storage from to (opt-tb-protocol/get-measure this from))))

(defn make [storage default-value] (->TbVarLatest storage default-value))
