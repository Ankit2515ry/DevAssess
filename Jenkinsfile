// Runs for every commit on main. The full pipeline (design 07 §10) grows from this in Phase 3.
pipeline {
    agent any
    options {
        timestamps()
        disableConcurrentBuilds()
        timeout(time: 30, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '20'))
    }
    triggers {
        pollSCM('* * * * *')   // looks for new commits every minute
    }
    stages {
        stage('Backend') {
            steps {
                sh './mvnw -B -ntp clean verify'
            }
        }
        stage('Frontend') {
            steps {
                dir('frontend') {
                    sh 'npm ci --no-audit --no-fund'
                    sh 'npm run typecheck'
                    sh 'npm test'
                    sh 'npm run build'
                }
            }
        }
        stage('Security') {
            steps {
                sh 'dev/security-scan.sh'
            }
        }
    }
    post {
        always {
            junit '**/target/*-reports/TEST-*.xml, frontend/reports/TEST-*.xml'
        }
    }
}
