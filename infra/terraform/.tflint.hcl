plugin "terraform" {
  enabled = true
  preset  = "recommended"
}

# Knows AWS, so it also catches mistakes such as instance types that do not exist.
plugin "aws" {
  enabled = true
  version = "0.50.0"
  source  = "github.com/terraform-linters/tflint-ruleset-aws"
}
