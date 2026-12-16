(ns auto-opti.random-value
  "A random value is either a literal or a draw of a distribution, read the same way with `value`.

  The choice between both is made once, when the random value is built, so `value` does no test."
  (:require
   [auto-opti.proba-dist :as opt-proba-dist]))

(defprotocol RandomValue
  (value [this]
   "Returns the literal, or a new draw of the distribution."))

(defrecord Literal [literal]
  RandomValue
    (value [_] literal))

(defrecord Drawn [distribution]
  RandomValue
    (value [_] (opt-proba-dist/draw distribution)))

(defn random-value
  "Returns a random value described by `desc`:
  * a map is the parameter map of a distribution (see `auto-opti.proba-dist/distribution`), each `value` is a draw,
  * any other value is a literal, each `value` returns it.

  Returns nil when `desc` is nil, or when the map doesn't build a distribution (a warning is then logged)."
  [desc]
  (cond
    (map? desc) (some-> (opt-proba-dist/distribution desc)
                        ->Drawn)
    (some? desc) (->Literal desc)
    :else nil))
