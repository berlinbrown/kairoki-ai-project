package kairoki

import java.net.URI
import java.net.http.{HttpClient,HttpRequest,HttpResponse,WebSocket}
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.concurrent.{LinkedBlockingQueue,TimeUnit}

class FoundationSuite extends munit.FunSuite:
  test("body uses energy, recovers, digests, feels delayed discomfort and can die") {
    val tired = Body(Vitals(fatigue=30))
    val moving = tired.advance(1,Motor.Forward,None)
    val resting = tired.advance(1,Motor.Rest,None)
    assert(moving.vitals.energy < resting.vitals.energy)
    assert(resting.vitals.fatigue < tired.vitals.fatigue)
    val meal = Meal(20,18,2,50)
    val first = tired.advance(1,Motor.Rest,Some(meal))
    assert(first.vitals.energy > 80 && first.vitals.fullness == 18)
    assertEquals(first.vitals.pain,0.0)
    val digested = Iterator.iterate(first)(_.advance(1,Motor.Rest,None)).drop(9).next()
    assert(digested.gut.isEmpty && digested.vitals.pain > 0)
    assert(!Iterator.iterate(tired)(_.advance(1,Motor.Rest,None)).drop(800).next().alive)
  }

  test("visual samples are RGB only and camera moves independently") {
    val sim = new Simulation(Run.fresh(42))
    val eye = sim.eye
    assertEquals(eye.length,12288)
    val e = sim.step(Some(Motor.LookRight))
    assertEquals(e.after.brightness,None)
    val next = sim.step(Some(Motor.LookRight))
    assertEquals(next.after.brightness,Some(sim.eye.iterator.map(_ & 255).sum/12288))
    assert(!eye.sameElements(sim.eye))
    assertEquals(sim.state.scene.pose.yaw,0.0)
    assertEquals(sim.state.memory.processed,7L)
    assertEquals(classOf[Observation].getDeclaredFields.map(_.getName).toSet,
      Set("tick","internal","touch","motion","vision","extra"))
    assertEquals(classOf[Vision].getDeclaredFields.map(_.getName).toList,List("rgb"))
    assertEquals(classOf[Controller].getDeclaredMethods.flatMap(_.getParameterTypes)
      .filter(c => Set("Scene","Item","Pose","Body","Kind").contains(c.getSimpleName)).length,0)
  }

  test("collision and consumption use physical range, forage regenerates") {
    val run = Run.fresh(12)
    val sim = new Simulation(run)
    sim.step(Some(Motor.Eat))
    assertEquals(sim.state.consumed,1L)
    assert(sim.state.body.vitals.fullness > 0)
    val scene = sim.state.scene
    assert(scene.move(Motor.Eat,2,20,true)._4.isEmpty)
    assert(scene.move(Motor.Eat,901,20,true)._4.isDefined)
    val edge = scene.copy(pose=Pose(z=24.69))
    val (_,motion,blocked,_,_) = edge.move(Motor.Forward,2,20,true)
    assert(blocked && motion.distance == 0)
  }

  test("same seed, checkpoint and process restart reproduce experience and camera") {
    val root = Files.createTempDirectory("kairoki")
    val a = new Simulation(Run.fresh(123))
    val b = new Simulation(Run.fresh(123))
    a.step(Some(Motor.Eat))
    b.step(Some(Motor.Eat))
    for _ <- 1 to 40 do assertEquals(a.step(),b.step())
    val id = a.state.memory.id
    val db = new Archive(root,id)
    db.save(a)
    db.close()
    val reopened = new Archive(root,id)
    val replay = reopened.read("latest").get
    reopened.close()
    assertEquals(replay.state,a.state)
    assert(replay.eye.sameElements(a.eye))
    for _ <- 1 to 80 do assertEquals(a.step(),replay.step())
    assertEquals(a.state,replay.state)
    assertEquals(a.state.memory.recent.size,32)
  }

  test("HTTP controls, websocket sensor, metrics, checkpoint and restart") {
    val dir = Files.createTempDirectory("kairoki-api")
    val client = HttpClient.newHttpClient()
    val app = Server.start(dir,0)
    val host = "127.0.0.1:"+app.port()
    def post(op: String) =
      val request = HttpRequest.newBuilder(URI.create("http://"+host+"/v1/"+op)).POST(HttpRequest.BodyPublishers.noBody()).build()
      val response = client.send(request,HttpResponse.BodyHandlers.ofString())
      assertEquals(response.statusCode(),200)
      response.body()
    try
      post("create?value=123")
      post("manual?value=Eat")
      assert(post("step").contains("\"consumed\":1"))
      post("checkpoint")
      val messages = new LinkedBlockingQueue[String]()
      val socket = client.newWebSocketBuilder().buildAsync(URI.create("ws://"+host+"/v1/live"),new WebSocket.Listener {
        override def onText(ws: WebSocket, msg: CharSequence, last: Boolean) =
          messages.offer(msg.toString)
          ws.request(1)
          null
      }).join()
      socket.sendBinary(ByteBuffer.allocate(12297).put(1.toByte).putLong(2L).position(0),true).join()
      assert((1 to 15).exists(_ => Option(messages.poll(1,TimeUnit.SECONDS)).exists(_.contains("\"accepted\":true"))))
      assert(post("step").contains("\"brightness\":0"))
      socket.abort()
      post("start")
      Thread.sleep(200)
      assert(!post("pause").contains("\"tick\":2,"))
      assert(post("restore").contains("\"tick\":1,"))
      assert(post("pause").contains("\"seed\":123"))
      assert(post("scan").contains("\"mode\":\"scan\""))
      assert(post("curiosity").contains("\"mode\":\"curiosity\""))
      val inspector = HttpRequest.newBuilder(URI.create("http://"+host+"/cortex")).build()
      assert(client.send(inspector,HttpResponse.BodyHandlers.ofString()).body().contains("Axon inspector"))
    finally app.stop()
    val again = new Lab(dir)
    try
      assertEquals(again.view.run.tick,1L)
      assertEquals(again.view.mode,"curiosity")
    finally again.close()
  }

  test("only one clock owns a directory and reset retains the seed") {
    val root = Files.createTempDirectory("kairoki-owner")
    val lab = new Lab(root,40)
    try
      intercept[java.nio.channels.OverlappingFileLockException](new Lab(root))
      val id = lab.view.run.memory.id
      val results = Vector.fill(40)(lab.command("step").run.memory.recent.last.after)
      assertEquals(results.count(_.brightness.isDefined),10)
      val run = lab.command("reset").run
      assert(run.memory.id != id)
      assertEquals(run.seed,42L)
      assertEquals(run.hz,40)
      assertEquals(run.tick,0L)
    finally lab.close()
  }

  test("baseline estimates use bounded past outcomes and CSV reports configuration") {
    val sim = new Simulation(Run.fresh(987))
    for _ <- 1 to 20 do sim.step(Some(Motor.Forward))
    val r = sim.state
    val activity = Baseline.activity(r.memory).get
    assert(activity.predictedEnergyChange.exists(_ < 0))
    assertEquals(activity.focus,"vision")
    assert(r.distance > 0)
    assert(Report.csv(r,1).contains(",987,20,20,1.0,"))
  }
