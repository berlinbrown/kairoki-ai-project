package kairoki.console

import kairoki.SequenceLab
import kairoki.neural.Population
import java.nio.file.{Files,Path}
import scala.util.control.NonFatal

final class ConsoleSession(seed: Long):
  private var net = new Population(seed)
  private def metrics(): Unit =
    println(s"seed=${net.seed} time=${net.millis} ms learning=${net.learning} spikes=${net.spikes()} strengthened=${net.strengthened}")

  private def activity(): Unit =
    for (name,from,until) <- List(("Excitatory",0,Population.excitatory),("Inhibitory",Population.excitatory,Population.size)) do
      val spikes = net.spikes(from,until)
      val rate = 1000.0*spikes/net.millis.max(1)/(until-from)
      println(f"$name%-12s $spikes%9d spikes   $rate%6.2f Hz/cell   " + "#"*rate.round.toInt.min(40))

  def execute(line: String): Boolean =
    val tokens = line.trim.split("\\s+").toList
    def upper(s: String) = s.toUpperCase(java.util.Locale.ROOT)
    def cue(s: String): Char =
      require(s.length==1,"Supply one letter A–Z")
      upper(s).head
    tokens match
      case List("quit" | "exit") => return false
      case List("help") =>
        println("""metrics                   Time, spikes and learned connections
activity                  Lifetime firing rates by population
neuron 184                Inspect a cell (0–999)
synapses 184              Inspect outgoing weights in mV
stimulate A               Pulse one ensemble and advance 20 ms
step 100                  Advance without external input (ms)
train ABCDEF 20           Repeat a sequence without gaps
predict C [32]            Rank successors using 1–64 cue cells (default 64)
learning on|off           Enable or freeze plasticity
reset [seed]              Start a fresh network
save file.knl             Create a neural checkpoint
load file.knl             Replace this session from a checkpoint
experiment [file.csv]     Run Experiment 001 on separate networks
quit                      End this session""")
      case List("metrics") => metrics()
      case List("activity") => activity()
      case List("neuron",id) =>
        val c = net.neuron(id.toInt)
        val kind = if c.excitatory then "excitatory" else "inhibitory"
        println(f"Cell ${c.id}%d $kind%s  potential=${c.voltage}%.3f mV  spikes=${c.spikes}%d  refractory=${c.refractoryMs}%d ms")
      case List("synapses",id) =>
        net.outgoing(id.toInt).grouped(4).foreach { row =>
          println(row.map(s => f"${s.target}%3d  ${s.weight}%+6.3f mV").mkString("   "))
        }
      case List("step",ms) =>
        net.step(ms.toInt)
        metrics()
      case List("stimulate",letter) =>
        net.present(cue(letter))
        metrics()
      case List("train",sequence,reps) =>
        net.train(upper(sequence),reps.toInt)
        metrics()
      case "predict" :: symbol :: args if args.length<=1 =>
        val ranked = net.predict(cue(symbol),args.headOption.fold(64)(_.toInt))
        println("Mean evoked current (mV equivalent)")
        ranked.take(5).foreach((ch,value) => println(f"$ch%c   $value%.4f"))
      case List("learning",value @ ("on" | "off")) =>
        net.learning = value=="on"
        metrics()
      case "reset" :: args if args.length<=1 =>
        net = new Population(args.headOption.fold(net.seed)(_.toLong))
        metrics()
      case List("save",file) =>
        net.save(Path.of(file))
        println(s"Saved $file")
      case List("load",file) =>
        net = Population.load(Path.of(file))
        metrics()
      case "experiment" :: args if args.length<=1 =>
        SequenceLab.run(net.seed,args.headOption.map(p => Path.of(p)))
      case _ => throw new IllegalArgumentException("Unknown command or missing argument. Type help.")
    true

object ConsoleMain:
  private def live(): Unit =
    val trial = new SequenceLab.Live(42)
    println("Live training  |  sequence changes every 15 seconds  |  Ctrl+C to stop")
    while !Thread.currentThread().isInterrupted do
      val r = trial.advance()
      println(f"${r.ms/1000}%6d s  ${r.sequence}%s  full=${r.hits}%d/6  half=${r.partial}%d/6  E/s=${r.excitatorySpikes}%d  I/s=${r.inhibitorySpikes}%d  strengthened=${r.strengthened}%d")
      Thread.sleep(1000)

  def main(args: Array[String]): Unit =
    println("KAIROKI  /  Neural Laboratory    1,000 cells   20,000 synapses   1 ms")
    val session = new ConsoleSession(42)
    def script(lines: Iterator[String]): Unit =
      lines.map(_.trim).filter(s => s.nonEmpty && !s.startsWith("#")).takeWhile { line =>
        println(s"kairoki> $line")
        session.execute(line)
      }.foreach(_ => ())

    args.toList match
      case List("--live") => live()
      case List("--demo") => SequenceLab.run(42,None)
      case List("--script",file) =>
        import scala.jdk.CollectionConverters.*
        script(Files.readAllLines(Path.of(file)).asScala.iterator)
      case Nil =>
        println("Type help for commands, experiment for the controlled trial, quit to exit.")
        var running = true
        while running do
          print("kairoki> ")
          Console.flush()
          val line = scala.io.StdIn.readLine()
          if line==null then running=false
          else if line.trim.nonEmpty then
            try running = session.execute(line)
            catch case NonFatal(e) => println(s"Error: ${e.getMessage}")
      case _ => throw new IllegalArgumentException("Expected --live, --demo or --script FILE")
