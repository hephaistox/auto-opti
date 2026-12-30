(ns auto-opti.seed
  "Seeds: the value that starts a generator, a uuid and only a uuid (a seed written as a string is read with
  `parse-uuid` where it comes in), and the seeds derived from it by address (REQ-GRA-001 to REQ-GRA-003, issue #31).

  The seed of the child `k` of a seed is a hash of both, so the seed of a task depends on its address only (the path
  of numbers and keywords from the root, see [[at-address]]), never on the order or the machine of its
  execution, and any address can be replayed alone. The hash mixes the two halves of 64 bits of the seed with `k` by
  the finalizer of SplitMix64, with the long arithmetic of `cljc-long`, so it is the same bit for bit in Clojure and in
  ClojureScript; the child seed is built from its two halves directly.

  This namespace knows no generator: generators (`auto-opti.prng`) depend on it, to check their seed and read its
  halves."
  (:require
   [cljc-long.core    :as l]
   [xoroshiro128.core :as xoro]
   #?(:cljs [goog.math.Long])))

(def schema "Malli schema of a seed." :uuid)

(def default
  "The seed of a generator built without one: every such generator gives the same draws, reproducible, and it is a
  root for the seeds by address."
  #uuid "54b9758a-906f-4ec9-b1eb-1efef7f67e3b")

(defn halves
  "The two halves of 64 bits of `seed`, the same as `xoroshiro128.core/uuid->seed128` on every platform. A uuid is
  stored as these two longs on the JVM, but as its text in javascript: there, they are read from its hexadecimal
  digits, 32 bits at a time, as the library parses them through sequences of characters, which is forty times slower
  and made the creation of a generator cost much more than its draws (issue #94). `goog.math.Long` is used directly
  in javascript, as cljc-long checks its arguments at each call, which costs 40% here."
  [seed]
  #?(:clj (xoro/uuid->seed128 seed)
     :cljs (let [s (str seed)
                 h #(js/parseInt (subs s %1 %2) 16)]
             [(goog.math.Long.fromBits (+ (* 65536 (h 9 13)) (h 14 18)) (h 0 8))
              (goog.math.Long.fromBits (h 28 36) (+ (* 65536 (h 19 23)) (h 24 28)))])))

(defn from-halves
  "The seed of the two halves of 64 bits `hi` and `lo`."
  [hi lo]
  #?(:clj (java.util.UUID. (long hi) (long lo))
     :cljs (let [^js hi hi
                 ^js lo lo
                 hex8 (fn [n]
                        (let [s (.toString (unsigned-bit-shift-right n 0) 16)]
                          (str (subs "00000000" (count s)) s)))
                 h (str (hex8 (.getHighBits hi))
                        (hex8 (.getLowBits hi))
                        (hex8 (.getHighBits lo))
                        (hex8 (.getLowBits lo)))]
             (uuid (str (subs h 0 8)
                        "-" (subs h 8 12)
                        "-" (subs h 12 16)
                        "-" (subs h 16 20)
                        "-" (subs h 20 32))))))

(defn- mix
  "The finalizer of SplitMix64 applied to `x` plus its increment: a long whose bits all depend on all those of `x`."
  [x]
  (xoro/value (xoro/splitmix64 x)))

(defn- step->long
  "The long standing for the step `k` of an address: a natural integer is itself, a keyword is a hash of its text,
  namespace included. `hash` is not used, as it has 32 bits only and may change with the version of the language."
  [k]
  (if (keyword? k)
    (reduce (fn [h c]
              (mix (l/bit-xor h
                              (l/long #?(:clj (int c)
                                         :cljs (.charCodeAt c 0))))))
            (l/long 0)
            (str k))
    (l/long k)))

(defn child
  "The seed of the child `k` of `seed`, a natural integer or a keyword (REQ-GRA-001)."
  [seed k]
  (let [[hi lo] (halves seed)
        k (step->long k)
        a (mix (l/bit-xor hi (mix k)))
        b (mix (l/bit-xor lo (l/bit-xor a (mix (l/bit-not k)))))]
    (from-halves a b)))

(defn at-address
  "The seed at `address`, a path of natural integers and keywords, from `seed`: the child of the child... of `seed`
  (REQ-GRA-002). The same `seed` and `address` always give the same seed, on every platform.

  What must draw the same numbers has the same address, what must draw independent ones has another:

  * `[:optimization 1]`, the choices of an optimizer in its run 1,
  * `[:evaluation 2 :demand]`, the random variable `:demand` in the replication 2. The run and the solution evaluated are
    not in it, so all solutions are compared on the same draws (REQ-GRA-004), and a variable drawn more often does not
    shift the others (REQ-GRA-005).

  For many addresses with the same beginning, compute its seed once, then the [[child]] of each: `(child (at-address seed
  [:a :b]) k)` is `(at-address seed [:a :b k])`."
  [seed address]
  (reduce child seed address))
