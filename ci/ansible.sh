#!/bin/sh
# Exécuté dans un conteneur : configure web1 et web2 (créés par Terraform)
set -e
cp -r /src/tp-ansible/ansible /tmp/ansible
cp /secrets/key /tmp/key
tr -d '\r' < /secrets/vault > /tmp/vault
chmod -R go-w /tmp/ansible
chmod 600 /tmp/key /tmp/vault
cd /tmp/ansible
cat > inventaire/hosts.ini <<INV
[web]
web1 ansible_host=host.docker.internal ansible_port=2221
web2 ansible_host=host.docker.internal ansible_port=2222
INV
export ANSIBLE_CONFIG=/tmp/ansible/ansible.cfg
ansible-playbook site.yml --private-key /tmp/key --vault-password-file /tmp/vault
