(ns auto-opti.prng.stateful-wrapper
  "Creates a stateful prng based on a stateless one."
  {:no-doc true}
  (:require
   [auto-opti.prng.stateful  :as opt-prng-stateful]
   [auto-opti.prng.stateless :as opt-prng-stateless]))

(declare make)

(defrecord PrngStatefulImpl [stateless-prng original-prng]
  opt-prng-stateful/PRNG
    (from-seed [_] (make original-prng))
    (jump [this] (do (swap! stateless-prng opt-prng-stateless/jump) this))
    (uuid-seed [_] (opt-prng-stateless/uuid-seed @stateless-prng))
    (reset [this] (do (reset! stateless-prng original-prng) this))
    ;; Built, not `assoc`: called on a record, it gets slower in JavaScript for every map of the caller
    (copy [_] (PrngStatefulImpl. (atom @stateless-prng) original-prng))
    (rnd-int [_ a b]
      (-> (swap-vals! stateless-prng opt-prng-stateless/next)
          first
          (opt-prng-stateless/peek-int a b)))
    (rnd-double [_ a b]
      (-> (swap-vals! stateless-prng opt-prng-stateless/next)
          first
          (opt-prng-stateless/peek-double a b))))

(defn make [stateless-prng] (->PrngStatefulImpl (atom stateless-prng) stateless-prng))
