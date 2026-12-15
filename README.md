This is my terminal based E-Mail client.

It uses a .lua config, which will automatically be generated at "~/.config/termail/config.lua"
In the config.lua you HAVE to specify at least one E-Mail and its password, to use termail. For each E-Mail entry you can specify the starting directory, when reading Mails from that E-Mail.

For each E-Mail provider you end up using you NEED to enter the addresses and ports for smtp and imap. Now the programm should work.

As for visuals termail is supposed to the defaults you set for your terminal(font, fornt color, font weight, usw.).
You can currently customize how many linebreaks in a row you allow and if you want your text wrapped or not.

I added a spamfilter to the app itself, because it seems easier to configure one spam filter, wich will work for all E-Mails no matter the provider, than having to do it for like 5 seperate accounts.
You can automatically flag specific E-Mail-Addresses and specific domains as spam. Furthermore you can specify regex for the subject line f.e. "(i?)Black Week", so every mail with Black Week in the subject line will be flagged as Spam.
Now you can decide what to do with Spam, as default it will just be hidden from you, but you can also automatically delete or move it to different directory.

To install:
   Currently there are 2 scripts to install termail with environment-variables and the default path to the configurations.
   Just go to the command for you OS and run it.
   If you want to do it manually go to releases, grab the newest .jar and do what ever you want.

Linux install:

    curl -fsSLO https://raw.githubusercontent.com/Broetchenenjoyer/termail/master/install.sh
    chmod +x install.sh
    ./install.sh

Windows install:
Currently doesn't work!!!
I will have to redo the entire Tui in a different Library or make my own for this to run on Windows.
You will have to restart your shell, to use the environment-variable

    irm https://raw.githubusercontent.com/Broetchenenjoyer/termail/master/install.ps1 -OutFile termail-update.ps1
    Set-ExecutionPolicy RemoteSigned -Scope CurrentUser
    .\termail-update.ps1


command stuff:
I am too lazy to put the explanations here and keep it up to date so just copy and use the command.

    termail help
