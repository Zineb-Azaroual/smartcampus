// Lance Maven avec sh sur un agent Linux et bat sur un agent Windows
def runMaven(String args) {
    if (isUnix()) {
        sh "mvn ${args}"
    } else {
        bat "mvn ${args}"
    }
}

pipeline {
    agent any

    options {
        // Le checkout est fait explicitement dans le stage Checkout
        skipDefaultCheckout()
    }

    triggers {
        // Vérifie le dépôt GitHub toutes les 2 minutes environ et lance le pipeline s'il y a un nouveau commit.
        // Marche même quand Jenkins tourne en local et que GitHub ne peut pas le joindre par webhook.
        pollSCM('H/2 * * * *')
    }

    tools {
        maven 'maven'
    }

    stages {
        stage('Checkout') {
            steps {
                script {
                    def scmVars = checkout scm
                    echo "Commit testé : ${scmVars.GIT_COMMIT} (branche ${scmVars.GIT_BRANCH})"
                }
            }
        }

        stage('Build') {
            steps {
                runMaven '-B clean package -DskipTests'
            }
        }

        stage('Test') {
            steps {
                runMaven '-B test'
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/*.xml', allowEmptyResults: true
                }
            }
        }
    }

    post {
        success {
            archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
        }
    }
}
