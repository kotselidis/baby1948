///usr/bin/env -S -u TORNADOVM_HOME jbang "$0" "$@" ; exit $?
//JAVA 25+
//DESCRIPTION A million Manchester Babies, the computer of 1948, run on the GPU. Quarkus, TornadoVM
//DEPS io.quarkus:quarkus-bom:4.0.1@pom
//DEPS io.quarkus:quarkus-rest-jackson
//DEPS io.quarkus:quarkus-websockets-next
//DEPS io.github.beehive-lab:tornado-api:8.3.1-jdk22plus
//DEPS io.github.beehive-lab:tornado-runtime:8.3.1-jdk22plus
//DEPS io.github.beehive-lab:tornado-drivers-cuda:8.3.1-jdk22plus
//DEPS io.github.beehive-lab:tornado-drivers-metal:8.3.1-jdk22plus
//COMPILE_OPTIONS -parameters --add-modules jdk.incubator.vector
//RUNTIME_OPTIONS --add-modules jdk.incubator.vector --enable-native-access=ALL-UNNAMED --add-opens java.base/java.lang=ALL-UNNAMED
//SOURCES src/main/java/demo/baby/Baby.java
//SOURCES src/main/java/demo/baby/CameraSocket.java
//SOURCES src/main/java/demo/baby/Door.java
//SOURCES src/main/java/demo/baby/HereSocket.java
//SOURCES src/main/java/demo/baby/Hunt.java
//SOURCES src/main/java/demo/baby/HuntSocket.java
//SOURCES src/main/java/demo/baby/Leave.java
//SOURCES src/main/java/demo/baby/Machines.java
//SOURCES src/main/java/demo/baby/Main.java
//SOURCES src/main/java/demo/baby/Programs.java
//SOURCES src/main/java/demo/baby/Room.java
//SOURCES src/main/java/demo/baby/Wall.java
//SOURCES src/main/java/demo/baby/WallSocket.java
//FILES META-INF/resources/app.js=src/main/resources/META-INF/resources/app.js
//FILES META-INF/resources/index.html=src/main/resources/META-INF/resources/index.html
//FILES META-INF/resources/replica.jpg=src/main/resources/META-INF/resources/replica.jpg
//FILES META-INF/resources/style.css=src/main/resources/META-INF/resources/style.css
//FILES META-INF/resources/tube.jpg=src/main/resources/META-INF/resources/tube.jpg
//FILES application.properties=src/main/resources/application.properties
//FILES data/versions.properties=src/main/resources/data/versions.properties
