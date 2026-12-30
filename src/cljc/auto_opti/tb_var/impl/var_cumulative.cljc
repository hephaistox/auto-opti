(ns auto-opti.tb-var.impl.var-cumulative
  "A `tb-var` holding a running total: a measure adds its value to the bucket where it is done and to every later one.

  * The `storage` keeps the total at each measured bucket; a bucket without measure has the total of the last measured
    one before it, `default-value` if there is none.
  * `last-bucket` is the last measured bucket and `last-total` its total: measuring in the order of the buckets stores
    one total, without reading the storage. A measure before `last-bucket` also updates the totals stored after it.
  * The values should be numerical to support +."
  {:no-doc true}
  (:require
   [auto-opti.tb-var.impl.storage-strategy :as opt-tb-ss]
   [auto-opti.tb-var.protocol              :as opt-tb-protocol]))

(defn- total-at
  [storage default-value bucket]
  (let [total (opt-tb-ss/get-before storage bucket)] (if (nil? total) default-value total)))

(defrecord TbVarCumulative [storage default-value last-bucket last-total]
  opt-tb-protocol/TimeBased
    (default [_] default-value)
    (get-measure [_ bucket] (total-at storage default-value bucket))
    (get-measures [_ buckets] (mapv #(total-at storage default-value %) buckets))
    (measure [_ bucket data]
      (let [new-last-total (+ last-total data)]
        (if (or (nil? last-bucket) (>= bucket last-bucket))
          (TbVarCumulative. (opt-tb-ss/assoc-date storage bucket new-last-total)
                            default-value
                            bucket
                            new-last-total)
          (TbVarCumulative.
           (-> storage
               (opt-tb-ss/assoc-date bucket (+ (total-at storage default-value bucket) data))
               (opt-tb-ss/update-after bucket #(+ % data)))
           default-value
           last-bucket
           new-last-total))))
  opt-tb-protocol/OverPeriod
    (stays [_ _from _to] nil)
    (offset [_ from] (- (total-at storage default-value (dec from)) default-value))
    (total [_ from to]
      (if (< from to)
        (- (total-at storage default-value (dec to)) (total-at storage default-value (dec from)))
        0))
    (values-sum [_ from to]
      (opt-tb-ss/sum-lasting storage from to (total-at storage default-value from))))

(defn make [storage default-value] (->TbVarCumulative storage default-value nil default-value))
