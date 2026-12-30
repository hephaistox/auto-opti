(ns auto-opti.tb-var.impl.var-filtered
  "A `tb-var` seeing another one, `tb-var`, over the buckets `[from;to[` only: `nil` outside. A `nil` bound limits
  nothing.

  * Every measure goes to `tb-var`, inside the period or not: a level measured before `from` is the one at `from`.
  * What adds up over time, as a running total, starts again at `from`, see `offset` of `auto-opti.tb-var.protocol`.
  * `tb-var` is kept as it is: it can be seen over several periods."
  {:no-doc true}
  (:require
   [auto-opti.tb-var.protocol :as opt-tb-protocol]))

(defn- within
  "The part of `[from;to[` seen."
  [period-from period-to from to]
  [(if (nil? period-from) from (max from period-from)) (if (nil? period-to) to (min to period-to))])

(defrecord TbVarFiltered [tb-var from to]
  opt-tb-protocol/TimeBased
    (default [_] (opt-tb-protocol/default tb-var))
    (get-measure [_ bucket]
      (when (and (or (nil? from) (<= from bucket)) (or (nil? to) (< bucket to)))
        (let [value (opt-tb-protocol/get-measure tb-var bucket)
              offset (when from (opt-tb-protocol/offset tb-var from))]
          (if (or (nil? value) (nil? offset)) value (- value offset)))))
    (get-measures [this buckets] (mapv #(opt-tb-protocol/get-measure this %) buckets))
    (measure [_ bucket data] (TbVarFiltered. (opt-tb-protocol/measure tb-var bucket data) from to))
  opt-tb-protocol/OverPeriod
    (stays [_ period-from period-to]
      (let [[seen-from seen-to] (within from to period-from period-to)]
        (opt-tb-protocol/stays tb-var seen-from seen-to)))
    ;; What `from` already subtracts is not to subtract again
    (offset [_ period-from]
      (when-let [offset (opt-tb-protocol/offset tb-var
                                                (if from (max from period-from) period-from))]
        (- offset (if from (opt-tb-protocol/offset tb-var from) 0))))
    (total [_ period-from period-to]
      (let [[seen-from seen-to] (within from to period-from period-to)]
        (opt-tb-protocol/total tb-var seen-from seen-to)))
    (values-sum [_ period-from period-to]
      (let [[seen-from seen-to] (within from to period-from period-to)
            [sum nb] (opt-tb-protocol/values-sum tb-var seen-from seen-to)
            offset (when from (opt-tb-protocol/offset tb-var from))]
        [(if offset (- sum (* offset nb)) sum) nb])))

(defn make [tb-var from to] (->TbVarFiltered tb-var from to))
