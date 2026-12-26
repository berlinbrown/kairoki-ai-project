package kairoki

object Report:
  val labels = Vector("energy","hunger","hydration","fullness","fatigue","pain","health")
  def values(r: Run, millis: Double): Vector[(String,String)] =
    val vm = Runtime.getRuntime
    val v = r.body.vitals.values
    val c = r.memory.cortex
    val s = c.scores
    val model = r.memory.model
    Vector("seed" -> r.seed.toString,"hz" -> r.hz.toString,"tick" -> r.tick.toString,
      "seconds" -> r.seconds.toString,"distance" -> r.distance.toString,
      "encountered" -> r.encountered.size.toString,"consumed" -> r.consumed.toString,
      "spent" -> r.body.spent.toString,"signals" -> r.memory.processed.toString,
      "experiences" -> r.memory.age.toString,"heapBytes" -> (vm.totalMemory()-vm.freeMemory()).toString,
      "stepMs" -> millis.toString,
      "planning" -> (r.memory.control==Control.Plan).toString,
      "transitions" -> model.edges.size.toString,
      "reliefTests" -> model.tested.toString,
      "reliefMAE" -> (model.error/model.tested.max(1)).toString,
      "noChangeMAE" -> (model.noChangeError/model.tested.max(1)).toString,
      "curiosity" -> r.memory.curiosity.toString, "corticalFrames" -> c.frames.toString,
      "traces" -> c.traces.size.toString, "synapses" -> c.synapseCount.toString,
      "targets" -> s.targets.toString, "predicted" -> s.predicted.toString, "hits" -> s.hits.toString,
      "coverage" -> s.coverage.toString, "accuracy" -> s.accuracy.toString,
      "matchedPersistence" -> s.persistence.toString, "combinedAccuracy" -> s.combined.toString,
      "persistence" -> (s.copies.toDouble/s.targets.max(1)).toString) ++ labels.zip(v.map(_.toString)) ++
      labels.zip(v.zip(Vitals().values)).map((k,p) => (k+"Change",(p._1-p._2).toString))

  def csv(r: Run, millis: Double): String =
    val pairs = ("id" -> r.memory.id) +: values(r,millis)
    pairs.map(_._1).mkString(",")+"\n"+pairs.map(_._2).mkString(",")+"\n"
