#!/bin/sh
export PROJDIR=$HOME/git/droid64
#export JAVA_HOME=/opt/jdk-11
export JAVA_HOME=/opt/jdk-27
export DROID64_OPTS=$*
export DROID64_HEAP=1g

error()
{
  echo "$*" >&2
  zenity --error --text="$*" --title='DroiD64 Failed!'
  exit 1
}

export MAVEN_JAVA_HOME=$JAVA_HOME
export PATH=$JAVA_HOME/bin:$PATH

cd "$PROJDIR"    || error "Failed to move to dir $PROJDIR"
[ -f "pom.xml" ] || error "No pom.xml file"
mvn package -P run-droid64 -DskipTests -Ddroid64.heap=$DROID64_HEAP $DROID64_OPTS || error "Failed to build"
exit 0
