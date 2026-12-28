package kairoki.neural

import java.io.{DataInputStream,DataOutputStream}
import java.nio.file.{Files,Path,StandardOpenOption}
import scala.util.Using

case class Cell(id: Int, excitatory: Boolean, voltage: Double, spikes: Long, refractoryMs: Int)
case class Connection(target: Int, weight: Double)

object Population:
  val size = 1000
  val excitatory = 800
  val fanOut = 20
  val period = 20
  val alphabet = ('A' to 'Z').toVector
  private val magic = 0x4b4e4c31 // KNL1, including topology and encoding algorithm
  private val leak = math.exp(-1.0/10)
  private val baseline = 0.65

  def load(path: Path): Population =
    Using.resource(new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(path)))) { in =>
      require(in.readInt()==magic,"Unsupported neural checkpoint")
      val p = new Population(in.readLong())
      p.time = in.readLong()
      require(p.time>=0,"Invalid time")
      p.learning = in.readBoolean()
      for i <- 0 until size do
        p.voltage(i) = in.readDouble()
        p.current(i) = in.readDouble()
        p.last(i) = in.readLong()
        p.count(i) = in.readLong()
        require(p.voltage(i).isFinite && p.current(i).isFinite && p.count(i)>=0,"Invalid cell")
      for i <- p.weights.indices do
        val w = in.readDouble()
        require(w.isFinite && w >= -4 && w <= 5,"Invalid weight")
        p.weights(i) = w
      require(in.read()== -1,"Trailing checkpoint bytes")
      p
    }

/** Single-owner leaky integrate-and-fire network. Synaptic currents arrive one tick later. */
final class Population(val seed: Long = 42):
  import Population.*
  private val rng = new java.util.Random(seed)
  private val targets = new Array[Int](size*fanOut)
  private val weights = new Array[Double](size*fanOut)
  private val voltage = Array.fill(size)(-70.0)
  private val current = new Array[Double](size)
  private val count = new Array[Long](size)
  private val last = Array.fill(size)(-100L)
  private val fired = new Array[Boolean](size)
  private var time = 0L
  var learning = true
  def millis = time

  // Fixed fan-out without self-edges or duplicate destinations.
  for source <- 0 until size do
    val chosen = scala.collection.mutable.Set(source)
    for k <- 0 until fanOut do
      var target = rng.nextInt(size)
      while !chosen.add(target) do target = rng.nextInt(size)
      val j = source*fanOut+k
      targets(j) = target
      weights(j) = if source>=excitatory then -4 else if target>=excitatory then 5 else baseline

  // Arbitrary overlapping sensory ensembles. No transition information is encoded here.
  private val codes = alphabet.map { _ =>
    val cells = scala.collection.mutable.LinkedHashSet.empty[Int]
    while cells.size < 64 do cells.add(rng.nextInt(excitatory))
    cells.toVector
  }

  def neuron(i: Int): Cell =
    require(i>=0 && i<size,"Neuron ID must be 0–999")
    Cell(i,i<excitatory,voltage(i),count(i),(2-(time-last(i))).max(0).toInt)

  def outgoing(i: Int): Vector[Connection] =
    require(i>=0 && i<size,"Neuron ID must be 0–999")
    Vector.tabulate(fanOut) { k =>
      val j = i*fanOut+k
      Connection(targets(j),weights(j))
    }

  def spikes(from: Int = 0, until: Int = size): Long = count.slice(from,until).sum
  def strengthened: Int = weights.indices.count(j =>
    j < excitatory*fanOut && targets(j)<excitatory && weights(j)>baseline)

  private def tick(): Unit =
    time += 1
    var i = 0
    while i < size do
      val ready = time-last(i)>2
      val potential = -70 + (voltage(i)+70)*leak + current(i)
      current(i) = 0
      fired(i) = ready && potential >= -55
      voltage(i) = if fired(i) || !ready then -70 else potential
      if fired(i) then count(i) += 1
      i += 1

    // Read all previous spike times before committing this tick's spikes.
    i = 0
    while i < size do
      val eligible = learning && i<excitatory && time-last(i)==period
      if fired(i) || eligible then
        var j = i*fanOut
        while j < (i+1)*fanOut do
          val dest = targets(j)
          if fired(i) then current(dest) += weights(j)
          if eligible && dest<excitatory then
            weights(j) = if fired(dest) then (weights(j)+0.35).min(4.0)
              else (weights(j)-0.025).max(baseline)
          j += 1
      i += 1
    i = 0
    while i<size do
      if fired(i) then last(i) = time
      i += 1

  def step(ms: Int): Unit =
    require(ms>=0,"Duration must be nonnegative")
    var remaining = ms
    while remaining>0 do
      tick()
      remaining -= 1

  def present(symbol: Char): Unit =
    require(alphabet.contains(symbol),"Use A–Z")
    codes(symbol-'A').foreach(i => current(i) += 25)
    step(period)

  def train(sequence: String, repetitions: Int): Unit =
    require(sequence.nonEmpty && sequence.forall(alphabet.contains),"Use letters A–Z")
    require(repetitions>0,"Expected positive repetition count")
    for _ <- 0 until repetitions do sequence.foreach(present)

  /** Read-only one-step probe. Rank target ensembles by their mean evoked current. */
  def predict(symbol: Char, keep: Int = 64): Vector[(Char,Double)] =
    require(alphabet.contains(symbol) && keep>=1 && keep<=64,"Use A–Z and 1–64 cue cells")
    val signal = new Array[Double](excitatory)
    for source <- codes(symbol-'A').take(keep); k <- 0 until fanOut do
      val j = source*fanOut+k
      if targets(j)<excitatory then signal(targets(j)) += weights(j)
    alphabet.zip(codes).map((ch,ids) => (ch,ids.map(signal).sum/ids.size))
      .sortBy((ch,score) => (-score,ch))

  def save(path: Path): Unit =
    Using.resource(new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(path,StandardOpenOption.CREATE_NEW)))) { out =>
      out.writeInt(magic)
      out.writeLong(seed)
      out.writeLong(time)
      out.writeBoolean(learning)
      for i <- 0 until size do
        out.writeDouble(voltage(i))
        out.writeDouble(current(i))
        out.writeLong(last(i))
        out.writeLong(count(i))
      weights.foreach(out.writeDouble)
    }
