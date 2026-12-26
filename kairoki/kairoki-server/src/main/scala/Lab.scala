package kairoki

import java.nio.file.{Files,Path,StandardCopyOption}
import java.util.concurrent.{Executors,TimeUnit}
import scala.util.control.NonFatal
import io.javalin.http.{BadRequestResponse,ConflictResponse}

case class View(run: Run, eye: Array[Byte], running: Boolean, speed: Int, manual: Option[Motor], ms: Double):
  def json(event: String): String =
    val fields = Report.values(run,ms).map((k,v) => s""""$k":$v""").mkString(",")
    val mode = if manual.isDefined then "manual" else "random"
    val m = run.memory
    val brightness = m.recent.lastOption.flatMap(_.after.brightness).getOrElse(-1)
    val activity = Baseline.activity(m)
    val focus = activity.fold("none")(_.focus)
    val drive = activity.fold(0.0)(_.drive)
    val prediction = activity.flatMap(_.predictedEnergyChange).fold("null")(_.toString)
    s"""{"v":1,"event":"$event","id":"${m.id}","running":$running,"speed":$speed,"mode":"$mode","motor":"${m.held}","brightness":$brightness,"alive":${run.body.alive},"focus":"$focus","drive":$drive,"predictedEnergyChange":$prediction,$fields}"""

class Lab(root: Path, hz: Int = 20) extends AutoCloseable:
  Files.createDirectories(root)
  private val pointer = root.resolve("active")
  private var sim = new Simulation(Run.fresh(42,hz))
  private val owner = java.nio.channels.FileChannel.open(root.resolve("clock.lock"),
    java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.WRITE)
  private var archive =
    try
      if owner.tryLock() == null then throw new IllegalStateException("Data directory already in use")
      val db = new Archive(root, if Files.exists(pointer) then Files.readString(pointer) else sim.state.memory.id)
      try
        if Files.exists(pointer) then sim = db.read("latest").get
        else
          db.save(sim)
          point()
        db
      catch
        case NonFatal(e) =>
          db.close()
          throw e
    catch
      case NonFatal(e) =>
        owner.close()
        throw e

  private def point(): Unit =
    val tmp = Files.writeString(root.resolve("active.tmp"),sim.state.memory.id)
    Files.move(tmp,pointer,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)

  private var playing = false
  private var manual = Option.empty[Motor]
  private var speed = 1
  private var ms = 0.0
  private val clock = Executors.newSingleThreadScheduledExecutor()
  private var task = Option.empty[java.util.concurrent.ScheduledFuture[?]]
  private var input = Option.empty[Vision]
  private var generation = 0L
  def view = synchronized(View(sim.state,sim.eye,playing,speed,manual,ms))
  def sensory(tick: Long, frame: Vision): Boolean = synchronized {
    val accepted = !playing && input.isEmpty && tick == sim.state.tick+1 && tick % (sim.state.hz/10) == 0
    if accepted then input = Some(frame)
    accepted
  }
  private def stop(): Unit =
    generation += 1
    playing = false
    task.foreach(_.cancel(false))
    task = None

  private def advance(): Unit =
    if !sim.state.body.alive then throw new ConflictResponse("Organism has died")
    val start = System.nanoTime()
    val event = sim.step(manual,input)
    input = None
    try archive.save(sim,event=Some(event))
    catch
      case NonFatal(e) =>
        stop()
        sim = archive.read("latest").get
        throw e
    ms = (System.nanoTime()-start)/1e6
    if !sim.state.body.alive then stop()

  private def play(): Unit =
    if !sim.state.body.alive then throw new ConflictResponse("Organism has died")
    stop()
    playing = true
    val token = generation
    val job: Runnable = () => synchronized {
      if playing && token == generation then
        try advance()
        catch
          case NonFatal(e) =>
            stop()
            e.printStackTrace()
    }
    task = Some(clock.scheduleAtFixedRate(job,0,1000000000L/(sim.state.hz*speed),TimeUnit.NANOSECONDS))

  def command(op: String, arg: String = ""): View = synchronized {
    op match
      case "start" | "resume" => play()
      case "pause" => stop()
      case "step" =>
        if playing then throw new ConflictResponse("Pause before stepping")
        advance()
      case "speed" =>
        speed = arg.toIntOption.filter(Set(1,2,4,8)).getOrElse(throw new BadRequestResponse("Invalid speed"))
        if playing then play()
      case "random" => manual = None
      case "manual" =>
        manual = Some(Motor.values.find(_.toString==arg).getOrElse(throw new BadRequestResponse("Unknown action")))
      case "checkpoint" => archive.save(sim,"checkpoint")
      case "restore" =>
        val saved = archive.read("checkpoint").getOrElse(throw new ConflictResponse("No checkpoint"))
        stop()
        archive.save(saved)
        sim = saved
        manual = None
        input = None
        ms = 0
      case "create" | "reset" =>
        val seed = if op=="reset" || arg.isEmpty then sim.state.seed else
          arg.toLongOption.getOrElse(throw new BadRequestResponse("Invalid seed"))
        stop()
        val next = new Simulation(Run.fresh(seed,hz))
        val db = new Archive(root,next.state.memory.id)
        db.save(next)
        archive.close()
        archive = db
        sim = next
        point()
        manual = None
        input = None
        ms = 0
      case _ => throw new BadRequestResponse("Unknown operation")
    view
  }
  def close(): Unit = synchronized {
    stop()
    clock.shutdownNow()
    try archive.close()
    finally owner.close()
  }
