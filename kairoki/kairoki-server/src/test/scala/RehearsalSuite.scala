package kairoki

import java.nio.ByteBuffer
import java.net.URI
import java.net.http.{HttpClient,HttpRequest,HttpResponse}
import java.nio.file.Files

class RehearsalSuite extends munit.FunSuite:
  test("plan mode changes the real decision when only the learned continuation changes") {
    val input = Observation(0,Vitals(),Touch(false),Motion(0,0,0),None)
    val start = Context.sense(Cortex(),Percept(0,input.internal,input.touch,input.motion,None))
    val middle = Context(100)
    val end = Context(200)
    def decide(recovery: Double): Motor =
      val moves = Motor.values.toVector.map {
        case Motor.Left => Transition(start,Motor.Left,middle,1,-1)
        case a => Transition(start,a,end,1,1)
      }
      val model = Rehearsal(moves :+ Transition(middle,Motor.Right,end,1,recovery))
      val brain = new Brain(Memory("trial",0,0,1,Motor.Rest,0,control=Control.Plan,model=model))
      brain.decide(input,None).action
    assertEquals(decide(10),Motor.Left)
    assert(decide(0) != Motor.Left)
  }

  test("internal demonstrations teach delayed benefit for any motor without a world or camera") {
    for motor <- Motor.values do
      val positive = InternalTrial.run(motor)
      assert(positive.immediate != motor)
      assertEquals(positive.planned,motor)
      assert(InternalTrial.run(motor,false).planned != motor)
  }

  test("rehearsal integrates uncertain outcomes and terminates cycles at the selected horizon") {
    val a = Context(1)
    val b = Context(2)
    val model = Rehearsal(Vector(Transition(a,Motor.Left,b,3,2),Transition(a,Motor.Left,Context(3),1,-2),
      Transition(b,Motor.Right,b,4,4)))
    val two = model.simulate(a,2).head
    assertEquals(two.immediate,1.0)
    assertEquals(two.probability,.75)
    assertEqualsDouble(two.value,1 + .9*.75*4,1e-10)
    assertEquals(two.route,Vector(Motor.Left,Motor.Right))
    assertEquals(model.simulate(a,8).head.route.size,8)
    assert(model.simulate(Context(0)).isEmpty)
    intercept[IllegalArgumentException](model.simulate(a,9))
  }

  test("model errors use the pre-update forecast and retention is bounded") {
    val before = Percept(0,Vitals(),Touch(false),Motion(0,0,0),None)
    val episode = Experience(Decision(1,before,Motor.Left,false),before.copy(tick=1))
    val source = Context(1)
    val first = Rehearsal().observe(source,source,episode)
    assertEquals(first.tested,0L)
    val surprise = episode.copy(after=episode.after.copy(internal=Vitals(pain=20)))
    val after = first.observe(source,source,surprise)
    assertEquals(after.tested,1L)
    assertEquals(after.error,4.0)
    assertEquals(after.edges.head.relief,-2.0)
    val full = (1 to 520).foldLeft(after)((m,i) => m.observe(Context(i),Context(i+1),episode))
    assertEquals(full.edges.size,Rehearsal.limit)
  }

  test("rehearsal has no physical or learned side effects and v3 replays planner decisions") {
    val sim = new Simulation(Run.fresh(42))
    sim.setControl(Control.Plan)
    for _ <- 1 to 120 do sim.step()
    val original = Codec.save(sim)
    val memory = sim.state.memory
    assert(memory.model.tested>0)
    for depth <- 1 to 8 do
      val runs = memory.rehearse(depth)
      assertEquals(runs,memory.rehearse(depth))
      assert(runs.forall(_.route.size<=depth))
    assert(original.sameElements(Codec.save(sim)))
    val loaded = Codec.load(original)
    assertEquals(loaded.state,sim.state)
    for _ <- 1 to 50 do assertEquals(loaded.step(),sim.step())
    assertEquals(loaded.state,sim.state)
  }

  test("v2 checkpoint retains sensory memory and policy with an initially empty internal model") {
    val sim = new Simulation(Run.fresh(45))
    sim.setCuriosity(true)
    for _ <- 1 to 20 do sim.step()
    val bytes = Codec.save(sim)
    val m = sim.state.memory
    val suffix = 2 + m.control.toString.length + 8*3 + 4 + m.model.edges.size*25
    val legacy = ByteBuffer.wrap(bytes.dropRight(suffix)).putInt(2).array()
    assertEquals(Codec.load(legacy).state.memory,m.copy(model=Rehearsal()))
  }

  test("rehearsal endpoint is read only, validates depth and accepts plan mode") {
    val app = Server.start(Files.createTempDirectory("kairoki-rehearsal"),0)
    val client = HttpClient.newHttpClient()
    def request(path: String, post: Boolean=false) =
      val builder = HttpRequest.newBuilder(URI.create(s"http://127.0.0.1:${app.port()}/$path"))
      if post then builder.POST(HttpRequest.BodyPublishers.noBody())
      client.send(builder.build(),HttpResponse.BodyHandlers.ofString())
    try
      assert(request("v1/plan",true).body().contains("\"mode\":\"plan\""))
      request("v1/step",true)
      val first = request("v1/mind?depth=2").body()
      assert(first.contains("\"tick\":1,"))
      assert(request("mind?depth=8").body().contains("Internal rehearsal"))
      assertEquals(request("v1/mind?depth=0").statusCode(),400)
      assertEquals(request("v1/mind?depth=2").body(),first)
    finally app.stop()
  }
