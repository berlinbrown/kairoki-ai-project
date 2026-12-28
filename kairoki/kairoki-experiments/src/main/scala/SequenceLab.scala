package kairoki

import kairoki.neural.Population
import java.nio.file.{Files,Path,StandardOpenOption}

object SequenceLab:
  val original = "ABCDEF"
  val changed = "ACEBFD"

  def hits(net: Population, sequence: String, keep: Int): Int =
    sequence.indices.count { i =>
      net.predict(sequence(i),keep).head._1 == sequence((i+1)%sequence.size)
    }

  /** One continuous population. Only the console paces these simulated seconds. */
  class Live(seed: Long):
    private val net = new Population(seed)
    def advance(): Result =
      val second = net.millis / 1000
      val sequence = if (second/15)%2==0 then original else changed
      val beforeE = net.spikes(0,Population.excitatory)
      val beforeI = net.spikes(Population.excitatory)
      for _ <- 0 until 1000/Population.period do
        val index = ((net.millis % 15000)/Population.period % sequence.length).toInt
        net.present(sequence(index))
      Result(seed,true,"live",net.millis,sequence,hits(net,sequence,64),hits(net,sequence,32),
        net.spikes(0,Population.excitatory)-beforeE,net.spikes(Population.excitatory)-beforeI,net.strengthened)

  case class Result(seed: Long, learning: Boolean, phase: String, ms: Long, sequence: String,
      hits: Int, partial: Int, excitatorySpikes: Long, inhibitorySpikes: Long, strengthened: Int):
    def csv = s"$seed,$learning,$phase,$ms,$sequence,$hits,$partial,${sequence.size},$excitatorySpikes,$inhibitorySpikes,$strengthened"

  def trial(seed: Long, plastic: Boolean): Vector[Result] =
    val net = new Population(seed)
    net.learning = plastic
    def measure(phase: String, sequence: String): Result =
      Result(seed,plastic,phase,net.millis,sequence,hits(net,sequence,64),hits(net,sequence,32),
        net.spikes(0,Population.excitatory),net.spikes(Population.excitatory),net.strengthened)
    val before = measure("before",original)
    net.train(original,1)
    val early = measure("one-pass",original)
    net.train(original,199)
    val trained = measure("trained",original)
    net.step(6000)
    val retained = measure("retention",original)
    val shift = measure("new-order",changed)
    net.train(changed,250)
    Vector(before,early,trained,retained,shift,measure("adapted",changed),measure("old-order",original))

  def run(seed: Long, file: Option[Path]): Unit =
    println(s"Experiment 001  |  seed $seed  |  60 simulated seconds per condition")
    println("Condition   Phase          ms   Sequence   Full   Half    E spikes   I spikes   Stronger")
    val rows = Vector(true,false).flatMap(trial(seed,_))
    rows.foreach { r =>
      val condition = if r.learning then "plastic" else "frozen"
      println(f"$condition%-11s ${r.phase}%-10s ${r.ms}%6d   ${r.sequence}%-9s ${r.hits}%d/6    ${r.partial}%d/6    ${r.excitatorySpikes}%8d   ${r.inhibitorySpikes}%8d   ${r.strengthened}%8d")
    }
    println("Full and Half count correct next letters with 64 and 32 active cue cells.")
    file.foreach { path =>
      val header = "seed,learning,phase,ms,sequence,hits,partialHits,targets,excitatorySpikes,inhibitorySpikes,strengthened"
      Files.writeString(path,(header +: rows.map(_.csv)).mkString("","\n","\n"),StandardOpenOption.CREATE_NEW)
      println(s"Saved $path")
    }
