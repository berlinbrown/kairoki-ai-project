package kairoki

import java.nio.file.{Files,Path,StandardOpenOption}

/** Run seed-matched trials without opening a server or modifying the active organism. */
object Batch:
  def scanMotor(tick: Long): Motor =
    if tick % 24 < 12 then Motor.LookRight else Motor.LookLeft

  def main(args: Array[String]): Unit =
    if args.take(2).sameElements(Array("--lab","sequence-learning")) then
      require(args.length<=4,"Expected --lab sequence-learning [output.csv [seed]]")
      SequenceLab.run(args.lift(3).fold(42L)(_.toLong),args.lift(2).map(p => Path.of(p)))
      return
    if args.length==2 && args(1)=="--internal" then
      Files.writeString(Path.of(args(0)),InternalTrial.csv,StandardOpenOption.CREATE_NEW)
      return
    require(args.length >= 3, "Expected output.csv ticks [--plan|--curiosity|--scan] seed ... or output.csv --internal")
    val ticks = args(1).toLong
    require(ticks > 0)
    val mode = args(2) match
      case "--curiosity" | "--scan" | "--plan" => args(2)
      case _ => "random"
    val seeds = args.drop(if mode=="random" then 2 else 3)
    require(seeds.nonEmpty)
    val rows = seeds.zipWithIndex.map { (seed,index) =>
      val sim = new Simulation(Run.fresh(seed.toLong))
      if mode=="--plan" then sim.setControl(Control.Plan)
      else sim.setCuriosity(mode=="--curiosity")
      val start = System.nanoTime()
      while sim.state.tick < ticks && sim.state.body.alive do
        val scan = Option.when(mode=="--scan")(scanMotor(sim.state.tick))
        sim.step(scan)
      val elapsed = (System.nanoTime()-start)/1e6
      val csv = Report.csv(sim.state,elapsed/sim.state.tick).linesIterator.zipWithIndex
        .map((line,i) => line + "," + (if i==0 then "protocol" else mode.stripPrefix("--")) + "\n").mkString
      if index == 0 then csv else csv.drop(csv.indexOf('\n')+1)
    }
    Files.writeString(Path.of(args(0)),rows.mkString,StandardOpenOption.CREATE_NEW)
