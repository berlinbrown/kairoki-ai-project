package kairoki

import java.awt.image.{BufferedImage, DataBufferInt}
import scala.math.*

/** Perspective projection with a ground plane and depth-tested spherical primitives. */
object Camera:
  def eye(scene: Scene, tick: Long, hz: Int): Vision =
    val pixels = render(scene, tick, hz, false, false).getRaster.getDataBuffer.asInstanceOf[DataBufferInt].getData
    Vision(Array.tabulate(12288)(i => (pixels(i / 3) >>> (16 - i % 3 * 8)).toByte))

  def render(scene: Scene, tick: Long, hz: Int, overview: Boolean, walking: Boolean): BufferedImage =
    val seconds = tick.toDouble/hz
    val w = if overview then 800 else 64
    val h = if overview then 450 else 64
    val image = new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB)
    val pixels = image.getRaster.getDataBuffer.asInstanceOf[DataBufferInt].getData
    val depth = Array.fill(w*h)(100.0)
    val p = scene.pose
    val angle = if overview then .42 else p.yaw + p.head
    val pitch = if overview then .82 else .24
    val height = if overview then 9.0 else .52
    val focal = w * (if overview then .76 else .56)
    val s = sin(angle)
    val c = cos(angle)
    val a = cos(pitch)
    val b = sin(pitch)
    val cx = p.x - (if overview then s*8 else 0)
    val cz = p.z - (if overview then c*8 else 0)
    val light = .68 + .32*cos(seconds * Pi / 90)
    def shade(color: Int, f: Double) =
      def channel(n: Int) = (((color >> n) & 255) * f * light).toInt.min(255)
      channel(16)*65536 + channel(8)*256 + channel(0)
    val pool = scene.items.head
    val shadows = new Array[Float](500*500)
    def shadow(x: Double,z: Double,r: Int): Unit =
      val left = ((x+25)*10).toInt
      val top = ((z+25)*10).toInt
      for dx <- -r to r; dz <- -r to r do
        val col = left+dx
        val row = top+dz
        if col>=0 && row>=0 && col<500 && row<500 then
          val weight = (1.0-(dx*dx+dz*dz).toDouble/(r*r)).max(0)
          val index = row*500+col
          shadows(index) = shadows(index).max((.42*weight).toFloat)
    for i <- scene.items if i.ready <= tick && i.kind != Kind.Pond do
      val r = if i.kind == Kind.Pine then 17 else if i.edible then 3 else 9
      shadow(i.x+r*.04,i.z,r)
    if overview then shadow(p.x,p.z,6)
    for y <- 0 until h do
      val down = (y-h/2)/focal
      val d = height/(b+down*a)
      val forward = (a-down*b)*d
      var x = 0
      while x < w do
        val side = (x-w/2)*d/focal
        val u = cx + side*c + forward*s
        val v = cz - side*s + forward*c
        val idx = y*w+x
        if d <= 0 || abs(u)>=25 || abs(v)>=25 then pixels(idx) = shade(0xb9dbde, .8+.3*y/h)
        else
          depth(idx) = d
          val noise = (((u*18).floor.toInt*73856093 ^ (v*18).floor.toInt*19349663) & 63)/400.0
          val shadeLoss = shadows(((v+25)*10).toInt*500+((u+25)*10).toInt)
          val water = pool.distance(u,v)
          val base = if water < 4 then 0x399eaa else if water < 4.25 || abs(u-3*sin(v*.4)-3)<.58 then 0xc4a36d
            else if sin(u)+cos(v*.8) > .65 then 0x99b85a else 0x80a654
          val ripple = if water < 4 then .12*sin(v*17+seconds*3+u*2) else 0.0
          pixels(idx) = shade(base, .93-shadeLoss+noise+ripple)
        x += 1

    def ball(x: Double, y: Double, z: Double, radius: Double, color: Int): Unit =
      val f = (x-cx)*s+(z-cz)*c
      val d = f*a+(height-y)*b
      if d <= .05 then return
      val scale = focal/d
      val ox = w/2+((x-cx)*c-(z-cz)*s)*scale
      val oy = h/2+((height-y)*a-f*b)*scale
      val r = (radius*scale).max(.65)
      if ox+r<0 || ox-r>=w || oy+r<0 || oy-r>=h then return
      var j = (oy-r).toInt.max(0)
      while j <= oy+r && j < h do
        var i = (ox-r).toInt.max(0)
        while i <= ox+r && i < w do
          val dx = (i-ox)/r
          val dy = (j-oy)/r
          val t = 1-dx*dx-dy*dy
          if t >= 0 then
            val normal = sqrt(t)
            val dist = d-radius*normal
            val k = j*w+i
            if dist < depth(k) then
              depth(k) = dist
              pixels(k) = shade(color,.66+.4*normal-.24*dx-.32*dy)
          i += 1
        j += 1

    def obscuresAnimal(i: Item): Boolean =
      val dx = p.x-i.x
      val dz = p.z-i.z
      val ahead = dx*s+dz*c
      overview && ahead>0 && ahead<4.5 && abs(dx*c-dz*s)<1.6
    for i <- scene.items if i.ready <= tick do
      val x = i.x
      val z = i.z
      i.kind match
        case Kind.Pine =>
          if obscuresAnimal(i) then ball(x,.1,z,.32,0x77543b)
          else
            for j <- 0 to 8 do ball(x,.18*j,z,.31,0x77543b)
            for j <- 0 to 3 do
              val green = if j%2==0 then 0x276849 else 0x42814c
              val radius = 1.18-j*.21
              ball(x,1.9+j*.56,z,radius,green)
              for k <- 0 to 4 do
                val angle = i.id + k*2*Pi/5
                ball(x+radius*.68*sin(angle),1.76+j*.56,z+radius*.68*cos(angle),radius*.48,green)
        case Kind.Shrub =>
          ball(x,.4,z,.58,0x488336)
          ball(x+.35,.35,z+.2,.36,0x679b39)
        case Kind.Stone => ball(x,.23,z,.66,0x90958a)
        case Kind.Pond => ()
        case k =>
          ball(x,.11,z,.105,0xffedc5)
          ball(x,.26,z,.17,if k==Kind.Berry then 0xe93653 else if k==Kind.Cap then 0xf9b635 else 0x994cc7)
    if overview then
      val stride = if walking then .08*sin(seconds*18) else 0.0
      def part(side: Double, front: Double, y: Double, r: Double, color: Int, yaw: Double = p.yaw) =
        ball(p.x+side*cos(yaw)+front*sin(yaw), y, p.z-side*sin(yaw)+front*cos(yaw),r,color)
      part(0,-.41,.33,.17,0xffefcb)
      for sign <- List(-1,1) do
        part(sign*.17,sign*stride,.12,.13,0x54392d)
        part(sign*.17,.31,.7,.115,0x613932,p.yaw+p.head)
      part(0,0,.32,.31,0xe67a2c)
      part(0,.28,.52,.245,0xffac4a,p.yaw+p.head)
      part(0,.51,.51,.09,0x292432,p.yaw+p.head)
    image
