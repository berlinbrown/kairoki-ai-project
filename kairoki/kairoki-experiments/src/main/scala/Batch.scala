package kairoki

import java.nio.file.{Files,Path,StandardOpenOption}

/** Run seed-matched trials without opening a server or modifying the active organism. */
object Batch:
  def main(args: Array[String]): Unit =
    require(args.length >= 3, "Expected output.csv ticks seed [seed ...]")
    val ticks = args(1).toLong
    require(ticks > 0)
    val rows = args.drop(2).zipWithIndex.map { (seed,index) =>
      val sim = new Simulation(Run.fresh(seed.toLong))
      val start = System.nanoTime()
      while sim.state.tick < ticks && sim.state.body.alive do sim.step()
      val elapsed = (System.nanoTime()-start)/1e6
      val csv = Report.csv(sim.state,elapsed/sim.state.tick)
      if index == 0 then csv else csv.drop(csv.indexOf('\n')+1)
    }
    Files.writeString(Path.of(args(0)),rows.mkString,StandardOpenOption.CREATE_NEW)
