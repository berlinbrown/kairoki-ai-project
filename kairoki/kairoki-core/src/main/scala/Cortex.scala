package kairoki

import scala.math.*

/** Dead reckoning in a private frame anchored at the first observation. */
case class PathEstimate(right: Double = 0, ahead: Double = 0, bearing: Double = 0, gaze: Double = 0):
  def integrate(m: Motion) =
    PathEstimate(right + sin(bearing)*m.distance, ahead + cos(bearing)*m.distance,
      bearing + m.turn, gaze + m.headTurn)

  def nearby(other: PathEstimate): Boolean =
    hypot(right-other.right,ahead-other.ahead) <= .65 &&
      cos(bearing + gaze - other.bearing - other.gaze) >= cos(.32)

/** A cell is identified by tile * 32 + the local feature index. */
object Retina:
  val columns = 3
  val tiles = 4
  val cells = 32
  val size = columns * tiles

  def encode(v: Vision): Vector[Int] =
    Vector.tabulate(size) { tile =>
      val col = tile / tiles
      val row = tile % tiles
      val left = col*64/columns
      val right = (col+1)*64/columns
      var red, green, blue, edge = 0
      var y = row*16
      while y < row*16+16 do
        var x = left
        while x < right do
          val i = (64*y+x)*3
          val r = v.rgb(i) & 255
          val g = v.rgb(i+1) & 255
          val b = v.rgb(i+2) & 255
          red += r
          green += g
          blue += b
          if x > left then
            edge += abs(r-(v.rgb(i-3)&255)) + abs(g-(v.rgb(i-2)&255)) + abs(b-(v.rgb(i-1)&255))
          x += 1
        y += 1
      val count = (right-left)*16
      val light = (red+green+blue)/(count*3*64)
      val high = max(red,max(green,blue))
      val hue = if high-min(red,min(green,blue)) < count*14 then 0
        else if high==red then 1 else if high==green then 2 else 3
      val texture = if edge > count*24 then 16 else 0
      tile*cells + texture + light*4 + hue
    }

/** A branch receives axons from one column. The view and motor gate its use.
  * Each postsynaptic target has a permanence in [1, 15].
  */
case class Synapse(axon: Int, cell: Int, permanence: Int)
case class Branch(synapses: Vector[Synapse] = Vector.empty):
  def predict(axons: Vector[Int]): Vector[Int] =
    val connected = synapses.filter(s => s.permanence >= 4 && axons.contains(s.axon))
    val potentials = connected.groupBy(_.cell).iterator.collect {
      case (cell,inputs) if inputs.size >= 3 => (cell,inputs.map(_.permanence).sum)
    }.toVector
    potentials.groupBy(_._1 / Retina.cells).valuesIterator
      .map(_.maxBy((id,weight) => (weight,-id))._1).toVector.sorted

  def adapt(axons: Vector[Int], firing: Vector[Int]): Branch =
    val updated = synapses.flatMap { s =>
      val p = if !axons.contains(s.axon) then s.permanence
        else if firing.contains(s.cell) then (s.permanence+3).min(15) else s.permanence-2
      Option.when(p>0)(s.copy(permanence=p))
    }
    val grown = for
      source <- axons
      target <- firing
      if !updated.exists(s => s.axon==source && s.cell==target)
    yield Synapse(source,target,3)
    Branch((updated ++ grown).sortBy(s => -s.permanence).take(64))

case class Projection(motor: Motor, trials: Int, branches: Vector[Branch]):
  def predict(axons: Vector[Int]) = branches.flatMap(_.predict(axons))
  def train(previous: Vector[Int], active: Vector[Int]): Projection =
    val next = branches.indices.toVector.map { col =>
      val from = col*Retina.tiles
      val until = from+Retina.tiles
      branches(col).adapt(previous.slice(from,until),active.slice(from,until))
    }
    copy(trials=trials+1,branches=next)

case class Trace(id: Long, origin: PathEstimate, pattern: Vector[Int],
    projections: Vector[Projection] = Vector.empty):
  def output(motor: Motor) = projections.find(_.motor==motor)
  def train(motor: Motor, previous: Vector[Int], active: Vector[Int]): Trace =
    val path = output(motor).getOrElse(Projection(motor,0,Vector.fill(Retina.columns)(Branch())))
    copy(projections=projections.filterNot(_.motor==motor) :+ path.train(previous,active))

case class Scores(targets: Long = 0, predicted: Long = 0, hits: Long = 0,
    copies: Long = 0, matchedCopies: Long = 0):
  def record(previous: Vector[Int], forecast: Vector[Int], actual: Vector[Int]): Scores =
    val same = actual.filter(previous.contains)
    copy(targets=targets+actual.size, predicted=predicted+forecast.size,
      hits=hits+actual.count(forecast.contains), copies=copies+same.size,
      matchedCopies=matchedCopies+same.count(forecast.contains))
  def coverage = predicted.toDouble / targets.max(1)
  def accuracy = hits.toDouble / predicted.max(1)
  def persistence = matchedCopies.toDouble / predicted.max(1)
  def combined = (hits+copies-matchedCopies).toDouble / targets.max(1)

/** Traces are kept in LRU order, with the current consensus at the end. */
case class Cortex(path: PathEstimate = PathEstimate(), traces: Vector[Trace] = Vector.empty,
    frames: Long = 0, active: Vector[Int] = Vector.empty, forecast: Vector[Int] = Vector.empty,
    votes: Vector[Long] = Vector.empty, scores: Scores = Scores(),
    pending: Option[Motor] = None, mixed: Boolean = false):
  def synapseCount = traces.iterator.flatMap(_.projections).flatMap(_.branches).map(_.synapses.size).sum

  def advance(motor: Motor, motion: Motion, sample: Option[Vision]): Cortex =
    val moved = copy(path=path.integrate(motion),pending=Some(motor),
      mixed=mixed || pending.exists(_ != motor))
    sample.fold(moved)(moved.observe)

  def observe(image: Vision): Cortex =
    // Compute from the prior trace before reading any target features.
    val command = pending.filterNot(_ => mixed)
    val predicted = (for
      prior <- traces.lastOption
      motor <- command
      output <- prior.output(motor)
    yield output.predict(active)).getOrElse(Vector.empty)
    val cells = Retina.encode(image)
    val scored = if active.isEmpty then scores else scores.record(active,predicted,cells)
    val learned = (traces.lastOption,command) match
      case (Some(prior),Some(motor)) => traces.init :+ prior.train(motor,active,cells)
      case _ => traces

    // Each column casts one vote for its best nearby match. Ties favor recency.
    val candidates = learned.reverse.filter(t => path.nearby(t.origin))
    val ballots = Vector.tabulate(Retina.columns) { col =>
      val start = col*Retina.tiles
      val local = cells.slice(start,start+Retina.tiles)
      val ranked = candidates.map(t => (t.id,local.count(t.pattern.contains)))
      ranked.maxByOption(_._2).filter(_._2 >= 3).fold(0L)(_._1)
    }
    val winner = candidates.find(t => ballots.count(_==t.id) >= 2)
      .getOrElse(Trace(frames+1,path,cells))
    val next = (learned.filterNot(_.id==winner.id) :+ winner).takeRight(Cortex.limit)
    copy(traces=next,frames=frames+1,active=cells,forecast=predicted,votes=ballots,
      scores=scored,pending=None,mixed=false)

object Cortex:
  val limit = 128

/** Intrinsic exploration. Hold a motor until the next sample, probe unfamiliar
  * transitions and prefer learned changes in the sensory pattern.
  */
object Curiosity extends Policy:
  def select(state: Memory, input: Percept): (Motor, Long, Int) =
    val cortex = state.cortex
    if cortex.pending.isDefined then return (state.held,state.rng,0)
    val next = state.rng * 6364136223846793005L + 1442695040888963407L
    val actions = Motor.values.toVector
    val offset = ((next >>> 32) % actions.size).toInt
    val ordered = actions.drop(offset) ++ actions.take(offset)
    val selected = ordered.maxBy { motor =>
      val projection = cortex.traces.lastOption.flatMap(_.output(motor))
      val novelty = 1.0 / sqrt(1.0 + projection.fold(0)(_.trials))
      val change = projection.fold(0)(_.predict(cortex.active).count(id => !cortex.active.contains(id)))
      novelty + .65*change/Retina.size
    }
    (selected,next,0)
