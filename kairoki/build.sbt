ThisBuild / scalaVersion := "3.9.0"
ThisBuild / organization := "ai.kairoki"
ThisBuild / version := "0.1.0"

lazy val core = project.in(file("kairoki-core"))
lazy val body = project.in(file("kairoki-body")).dependsOn(core)
lazy val world = project.in(file("kairoki-world")).dependsOn(core)
lazy val runtime = project.in(file("kairoki-runtime")).dependsOn(core, body, world)
lazy val persistence = project.in(file("kairoki-persistence")).dependsOn(runtime).settings(
  libraryDependencies += "org.xerial" % "sqlite-jdbc" % "3.49.1.0"
)
lazy val experiments = project.in(file("kairoki-experiments")).dependsOn(runtime)
lazy val server = project.in(file("kairoki-server")).dependsOn(persistence, experiments).settings(
  libraryDependencies ++= Seq(
    "io.javalin" % "javalin" % "6.6.0",
    "org.slf4j" % "slf4j-simple" % "2.0.17",
    "org.scalameta" %% "munit" % "1.3.6" % Test
  )
)
lazy val root = project.in(file(".")).aggregate(core, body, world, runtime, persistence, experiments, server)

server / Compile / run / fork := true
server / Compile / run / baseDirectory := file(".").getCanonicalFile
server / Compile / run / javaOptions ++= Seq("-Djava.awt.headless=true", "--enable-native-access=ALL-UNNAMED")
server / Compile / run / mainClass := Some("kairoki.Server")
