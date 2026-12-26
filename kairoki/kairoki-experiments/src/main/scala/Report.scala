package kairoki

object Report:
  val labels = Vector("energy","hunger","hydration","fullness","fatigue","pain","health")
  def values(r: Run, millis: Double): Vector[(String,String)] =
    val vm = Runtime.getRuntime
    val v = r.body.vitals.values
    Vector("seed" -> r.seed.toString,"hz" -> r.hz.toString,"tick" -> r.tick.toString,
      "seconds" -> r.seconds.toString,"distance" -> r.distance.toString,
      "encountered" -> r.encountered.size.toString,"consumed" -> r.consumed.toString,
      "spent" -> r.body.spent.toString,"signals" -> r.memory.processed.toString,
      "experiences" -> r.memory.age.toString,"heapBytes" -> (vm.totalMemory()-vm.freeMemory()).toString,
      "stepMs" -> millis.toString) ++ labels.zip(v.map(_.toString)) ++
      labels.zip(v.zip(Vitals().values)).map((k,p) => (k+"Change",(p._1-p._2).toString))

  def csv(r: Run, millis: Double): String =
    val pairs = ("id" -> r.memory.id) +: values(r,millis)
    pairs.map(_._1).mkString(",")+"\n"+pairs.map(_._2).mkString(",")+"\n"
