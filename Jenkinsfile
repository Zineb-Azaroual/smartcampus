// Jenkins installé sur Windows, Docker Desktop et Minikube (lancer 'minikube start' avant)
pipeline {
    agent any
    options { skipDefaultCheckout(); disableConcurrentBuilds() }
    triggers { pollSCM('H/2 * * * *') }
    tools { maven 'maven' }

    stages {
        stage('1. Checkout') { steps { checkout scm } }

        stage('2. Build et tests') {
            steps { bat 'mvn -B clean package' }
            post { always { junit testResults: 'target/surefire-reports/*.xml', allowEmptyResults: true } }
        }

        stage('3. Image Docker') {
            steps { bat 'docker build -f Dockerfile.jenkins -t smartcampus:%BUILD_NUMBER% .' }
        }

        stage('4. Terraform') {
            steps {
                dir('infra/terraform') {
                    bat 'terraform init -input=false'
                    bat 'terraform apply -auto-approve -input=false'
                }
                dir('tp-ansible/terraform') {
                    bat 'terraform init -input=false'
                    bat 'terraform apply -auto-approve -input=false'
                }
            }
        }

        stage('5. Ansible') {
            steps {
                withCredentials([file(credentialsId: 'ansible-ssh-key', variable: 'SSH_KEY'),
                                 file(credentialsId: 'ansible-vault-pass', variable: 'VAULT_PASS')]) {
                    bat 'docker build -t smartcampus-ansible ci'
                    bat 'docker run --rm -v "%WORKSPACE%:/src:ro" -v "%SSH_KEY%:/secrets/key:ro" -v "%VAULT_PASS%:/secrets/vault:ro" smartcampus-ansible sh -c "tr -d \'\\r\' < /src/ci/ansible.sh | sh"'
                }
            }
        }

        stage('6. Kubernetes') {
            steps {
                withEnv(['MINIKUBE_HOME=C:\\Users\\Dell Latitude 5410']) {
                    withCredentials([file(credentialsId: 'kubeconfig', variable: 'KUBECONFIG')]) {
                        bat 'minikube image load smartcampus:%BUILD_NUMBER%'
                        powershell '''
                            (Get-Content k8s/smartcampus.yaml) -replace 'IMAGE_TAG', $env:BUILD_NUMBER | kubectl apply -f -
                            if ($LASTEXITCODE -ne 0) { exit 1 }
                            kubectl rollout status deployment/smartcampus --timeout=300s
                            if ($LASTEXITCODE -ne 0) { exit 1 }
                        '''
                    }
                }
            }
        }

        stage('7. Verification') {
            steps {
                withCredentials([file(credentialsId: 'kubeconfig', variable: 'KUBECONFIG')]) {
                    bat 'kubectl exec deployment/smartcampus -- curl -fsS http://localhost:8081/api/health'
                }
            }
        }
    }

    post {
        success { archiveArtifacts artifacts: 'target/*.jar', fingerprint: true }
    }
}
