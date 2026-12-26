package kairoki

import io.javalin.Javalin
import io.javalin.http.Context
import io.javalin.websocket.WsContext
import java.nio.ByteBuffer
import java.nio.file.Path
import java.util.concurrent.{ConcurrentHashMap,Executors,TimeUnit}
import scala.util.control.NonFatal

object Server:
  def start(root: Path, port: Int, hz: Int = 20): Javalin =
    val app = Javalin.create()
    val lab = new Lab(root,hz)
    val sockets = new ConcurrentHashMap[String,WsContext]()
    val feed = Executors.newSingleThreadScheduledExecutor()
    val active = new java.util.concurrent.atomic.AtomicBoolean(true)
    var cached = Option.empty[(View,Array[Byte])]
    def image(): Array[Byte] = app.synchronized {
      val view = lab.view
      cached match
        case Some((previous,bytes)) if (previous.run eq view.run) &&
            previous.running == view.running && previous.manual == view.manual && previous.mode == view.mode &&
            previous.speed == view.speed => bytes
        case _ =>
          val bytes = Dashboard.png(view)
          cached = Some(view -> bytes)
          bytes
    }
    def json(ctx: Context,v: View,op: String): Unit =
      ctx.contentType("application/json").result(v.json(op))
    app.get("/",ctx => ctx.html(Dashboard.page))
    app.get("/cortex",ctx => ctx.html(Circuit.page(lab.view)))
    def mind(ctx: Context): Mind =
      val depth = Option(ctx.queryParam("depth")).fold(Rehearsal.horizon) { raw =>
        raw.toIntOption.filter(n => n>=1 && n<=Rehearsal.maxHorizon)
          .getOrElse(throw new io.javalin.http.BadRequestResponse("Depth must be 1 through 8"))
      }
      Mind(lab.view.run.memory,depth)
    app.get("/mind",ctx => ctx.html(mind(ctx).page))
    app.get("/v1/mind",ctx => ctx.contentType("application/json").result(mind(ctx).json))
    app.get("/v1/export.csv",ctx =>
      val v = lab.view
      ctx.contentType("text/csv").result(Report.csv(v.run,v.ms)))
    for path <- List("brain","body","metrics") do
      app.get(s"/v1/$path",ctx => json(ctx,lab.view,path))
    app.post("/v1/{op}",ctx =>
      val op = ctx.pathParam("op")
      json(ctx,lab.command(op,Option(ctx.queryParam("value")).getOrElse("")),op))
    def control(ctx: Context,arg: String): Unit =
      val op = ctx.pathParam("op")
      val v = lab.command(op,arg)
      ctx.result(s"$op applied at tick ${v.run.tick}.")
    app.post("/controls/{op}",ctx => control(ctx,""))
    app.post("/controls/{op}/{arg}",ctx => control(ctx,ctx.pathParam("arg")))
    app.get("/frame.png",ctx => ctx.contentType("image/png").result(image()))
    app.get("/live",ctx =>
      ctx.header("Cache-Control","no-store").contentType("multipart/x-mixed-replace; boundary=frame")
      val out = ctx.outputStream()
      try
        while active.get() do
          val bytes = image()
          out.write(s"--frame\r\nContent-Type: image/png\r\nContent-Length: ${bytes.length}\r\n\r\n".getBytes)
          out.write(bytes)
          out.write("\r\n".getBytes)
          out.flush()
          Thread.sleep(70)
      catch case _: java.io.IOException => ())
    app.ws("/v1/live",ws =>
      ws.onConnect(ctx => sockets.put(ctx.sessionId(),ctx))
      ws.onClose(ctx => sockets.remove(ctx.sessionId()))
      ws.onBinaryMessage(ctx =>
        val data = ByteBuffer.wrap(ctx.data(),ctx.offset(),ctx.length())
        val accepted = if data.remaining()==12297 && data.get()==1 then
          val tick = data.getLong()
          val pixels = new Array[Byte](12288)
          data.get(pixels)
          lab.sensory(tick,Vision(pixels))
        else false
        ctx.send(s"""{"v":1,"accepted":$accepted}""")))
    val broadcast: Runnable = () =>
      if !sockets.isEmpty then
        val v = lab.view
        sockets.forEach((id,client) =>
          try
            client.send(v.json("activity"))
            client.send(ByteBuffer.allocate(12297).put(1.toByte).putLong(v.run.tick-v.run.tick%(v.run.hz/10)).put(v.eye).flip())
          catch case NonFatal(_) => sockets.remove(id))
    feed.scheduleAtFixedRate(broadcast,0,100,TimeUnit.MILLISECONDS)
    app.events(e => e.serverStopping(() =>
      active.set(false)
      feed.shutdownNow()
      lab.close()))
    app.start("127.0.0.1",port)

  def main(args: Array[String]): Unit =
    start(Path.of(args.lift(2).getOrElse("data")),args.headOption.fold(7070)(_.toInt),args.lift(1).fold(20)(_.toInt))
