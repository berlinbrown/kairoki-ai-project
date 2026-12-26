package kairoki

import java.awt.{Color,Font,RenderingHints}
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

object Dashboard:
  private def button(op: String, label: String) =
    s"""<button formaction="/controls/$op">$label</button>"""
  val page = s"""<!doctype html><html lang="en"><meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Kairoki • Field station</title>
    <style>
    *{box-sizing:border-box}body{background:#091716;color:#e2eee8;font:15px system-ui;margin:2% auto;width:min(96%,1240px)}
    header,form,section{display:flex;align-items:center;flex-wrap:wrap;gap:8px}
    header{margin:16px 0}strong{font-size:24px;letter-spacing:-1px}span,a{color:#76dfbe}
    header span,small{letter-spacing:2px;font-size:11px}a{margin-left:auto}
    img{width:100%;display:block;border-radius:14px;background:#112826}
    button{font:inherit;font-size:14px;background:#1d3633;color:inherit;border:1px solid #35514e;
    padding:9px 14px;border-radius:8px;cursor:pointer}button:hover,button:focus,.go{color:#092321;background:#7be6c1}
    section{margin:14px 0}small{width:108px;color:#afc4bf}iframe{border:none;width:100%;height:34px;background:#deeae6;border-radius:8px}
    </style><header><strong>Kairoki</strong><span> / FIELD STATION &nbsp; 01</span><a href="/v1/export.csv">Export CSV ↓</a></header>
    <img src="/live" width="1200" style="height:auto" alt="Live ecosystem, RGB sensor, body state and experiment metrics">
    <form method="post" target="receipt"><section><small>SIMULATION</small>
    <button class="go" formaction="/controls/start">▶ Run</button>${button("pause","Pause")}${button("step","Step +1")}
    ${List(1,2,4,8).map(n=>button(s"speed/$n",s"$n×")).mkString}
    ${button("checkpoint","Save")}${button("restore","Restore")}${button("reset","New run")}</section>
    <section><small>CONTROLLER</small>${button("random","Random")}
    ${Motor.values.map(m => button(s"manual/$m",m.toString)).mkString}</section></form>
    <iframe name="receipt" title="Command feedback" srcdoc="Select a motor to hold it in manual mode. Run or step to apply. Learned control is unavailable."></iframe></html>"""

  def png(v: View): Array[Byte] =
    val r = v.run
    val m = r.memory
    val canvas = new BufferedImage(1200,650,BufferedImage.TYPE_INT_RGB)
    val g = canvas.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    def fill(x: Int,y: Int,w: Int,h: Int,color: Int): Unit =
      g.setColor(new Color(color))
      g.fillRect(x,y,w,h)
    def label(x: Int,y: Int,text: String,size: Int = 15,color: Int = 0xdcebe6): Unit =
      g.setFont(new Font("SansSerif",Font.PLAIN,size))
      g.setColor(new Color(color))
      g.drawString(text,x,y)
    val mint = 0x78e9c2
    val dim = 0xa2bbb5
    fill(0,0,1200,650,0x112624)
    g.drawImage(Camera.render(r.scene,r.tick,r.hz,true,m.held==Motor.Forward),0,0,null)
    fill(16,16,195,34,0x112624)
    val status = if !r.body.alive then "DEAD" else if v.running then "LIVE" else "PAUSED"
    label(30,39,s"●  $status    ${v.speed}×    T+${r.seconds.toInt} s",15,mint)
    label(828,34,"01    OPTICAL INPUT",14,mint)
    for j <- 0 until 4096 do
      def rgb(i: Int) = v.eye(3*j+i) & 255
      fill(828+j%64*3,52+j/64*3,3,3,rgb(0)*65536+rgb(1)*256+rgb(2))
    label(1040,80,"64 × 64 RGB")
    label(1040,107,"10 Hz",16,dim)
    label(1040,156,"SIGNALS",13,dim)
    label(1040,181,m.processed.toString,22)
    label(1040,217,if m.recent.lastOption.exists(_.after.touch.contact) then "Contact" else "Clear",15,mint)
    label(828,286,"02    BIOLOGY",14,mint)
    for ((name,value),i) <- Report.labels.zip(r.body.vitals.values).zipWithIndex do
      val y = 325+i*42
      label(828,y,name.capitalize)
      fill(930,y-10,174,8,0x304a45)
      fill(930,y-10,(value*1.74).toInt,8,if Set(1,4,5)(i) then 0xf6ba70 else mint)
      label(1118,y,f"$value%.1f")
    label(828,625,s"Seed  ${r.seed}     /     ${r.hz} Hz",15,dim)
    val mode = if v.manual.isDefined then "Manual" else "Random"
    label(24,486,s"03    BRAIN    /    ${m.id.take(8)}",14,mint)
    label(24,524,s"$mode  ·  ${v.manual.getOrElse(m.held)}",23)
    label(24,557,s"${m.age} experiences",16)
    label(24,588,f"Age  ${r.seconds}%.2f s   /   ${v.ms}%.2f ms per step",14,dim)
    label(24,618,f"${r.distance}%.1f m   /   ${r.encountered.size} encountered",14,dim)
    label(322,486,"04    RECENT EVENTS",14,mint)
    for (e,i) <- m.recent.reverse.take(5).zipWithIndex do
      val activity = e.after.brightness.fold("—")(x=>s"RGB $x")
      label(322,519+i*25,s"#${e.after.tick}  ${e.decision.action}   $activity",14)
    label(584,486,s"05    INTAKE    /    ${r.consumed}",14,mint)
    if r.meals.isEmpty then label(584,520,"No intake yet",15,dim)
    for ((t,k),i) <- r.meals.reverse.take(5).zipWithIndex do label(584,519+i*25,s"#$t    $k")
    g.dispose()
    val output = new ByteArrayOutputStream()
    ImageIO.write(canvas,"png",output)
    output.toByteArray
