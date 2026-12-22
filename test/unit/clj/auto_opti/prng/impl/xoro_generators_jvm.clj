(ns auto-opti.prng.impl.xoro-generators-jvm
  "Map-based generators of the JVM xoro* prngs, for the quality suites and the benchmarks only.

  Production code uses `make` of each prng, which returns a `PRNG`."
  (:require
   [auto-opti.prng.impl.xoro-common-jvm  :as xoro-common]
   [auto-opti.prng.impl.xoroshiro128-jvm :as xoroshiro128]
   [auto-opti.prng.impl.xoshiro256-jvm   :as xoshiro256])
  (:import [java.util UUID]))

(defn remainder-unsigned
  "Unsigned remainder operation"
  ^long [^long x ^long m]
  (java.lang.Long/remainderUnsigned x m))

;; ********************************************************************************
;; Generator factories - build a no-arg generator closing over the mutable state.
;; `next!` mutates `state` and returns the raw 64-bit value.

(defn next-raw-fn
  "Create a function generating raw integers in `[0; Integer/MAX_VALUE[`."
  [next! ^longs state]
  (fn []
    (let [x (long (next! state))] (bit-and (unsigned-bit-shift-right x 33) Integer/MAX_VALUE))))

(defn next-int-fn
  "Create a function generating integers in range `[a; b[`.

  Trade-off version favouring speed over strict uniformity."
  [next! ^longs state ^long a ^long b]
  (let [range (long (- b a))] (fn [] (xoro-common/raw->int (long (next! state)) a range))))

(defn next-int-fn-uniformity-efficient
  "Create a function generating integers in range `[a; b[`.

  This version is efficient regarding uniformity."
  [next! ^longs state ^long a ^long b]
  (let [range (long (- b a))]
    (fn [] (let [x (long (next! state)) r (remainder-unsigned x range)] (+ a r)))))

(defn next-double-fn
  "Create a function generating doubles in range `[a; b[`."
  [next! ^longs state ^double a ^double b]
  (let [range (double (- b a))] (fn [] (xoro-common/raw->double (long (next! state)) a range))))

(defn xoroshiro128-generators
  "Create the raw generator map used for benchmarking and the map-based quality
  suite. Returns a map of range generators closing over a shared mutable state."
  [^UUID uuid-seed]
  (let [state (xoroshiro128/uuid->state uuid-seed)]
    {:state state
     :seed uuid-seed
     :meta {:state-bits 128
            :platform :clojure}
     :next-double (fn [a b] (next-double-fn xoroshiro128/xoroshiro-next! state a b))
     :next-raw (fn [] (next-raw-fn xoroshiro128/xoroshiro-next! state))
     :next-int (fn [a b] (next-int-fn xoroshiro128/xoroshiro-next! state a b))
     :next-intu (fn [a b]
                  (next-int-fn-uniformity-efficient xoroshiro128/xoroshiro-next! state a b))}))

(defn xoshiro256-generators
  "Create the raw generator map used for benchmarking and the map-based quality
  suite."
  [^UUID uuid-seed]
  (let [state (xoshiro256/uuid->state uuid-seed)]
    {:state state
     :seed uuid-seed
     :meta {:state-bits 256
            :platform :clojure}
     :next-double (fn [a b] (next-double-fn xoshiro256/xoroshiro-next! state a b))
     :next-raw (fn [] (next-raw-fn xoshiro256/xoroshiro-next! state))
     :next-int (fn [a b] (next-int-fn xoshiro256/xoroshiro-next! state a b))
     :next-intu (fn [a b]
                  (next-int-fn-uniformity-efficient xoshiro256/xoroshiro-next! state a b))}))
