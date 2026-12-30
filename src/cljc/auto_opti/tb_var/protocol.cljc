(ns auto-opti.tb-var.protocol
  "Time-based measures.
  This namespace could be used to creates new `tb-var` implementation."
  {:no-doc true})

(defprotocol TimeBased
  (default [this]
   "Default value before measurement.")
  (get-measure [this bucket]
   "Returns the data stored at time `bucket`.")
  (get-measures [this buckets]
   "Returns the measures for each element in `buckets`.")
  (measure [this bucket data]
   "Returns a new instance of TimeBased with `data` measured at time `bucket`. The effect will depend on the kind of TimeBased."))

(defprotocol OverPeriod
  "Readings of a `TimeBased` over the buckets `[from;to[`, both integers. Every `TimeBased` implements it: what it does not
  know is `nil`."
  (stays [this from to]
   "The stays begun and ended in `[from;to[` of the keys the values are made of, `nil` when the values do not last.")
  (offset [this from]
   "What the values from `from` on owe to the measures before it, to subtract to start again at `from`; `nil` when they
   owe nothing.")
  (total [this from to]
   "The sum over `[from;to[`, `nil` when it is not known: of what is measured when the measures add up, of the value at
   each bucket for a level.")
  (values-sum [this from to]
   "The pair of the sum of the values at each bucket of `[from;to[` and of the number of buckets with a value."))
