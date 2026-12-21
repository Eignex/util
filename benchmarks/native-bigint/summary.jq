def median: sort | length as $n | (.[($n/2|floor)] + .[(($n-1)/2|floor)])/2;
def pretty: (. * 100 | round) / 100;
def pair:
    sort_by(.arm) |
    if length != 2 or .[0].arm != "baseline" or .[1].arm != "candidate" or .[0].check != .[1].check
    then error("missing arm or inconsistent results") else . end |
    {baseline:.[0].cpu,candidate:.[1].cpu,cpu:(.[0].cpu/.[1].cpu),wall:(.[0].wall/.[1].wall)};
[inputs | split("\t") | select(.[0]!="round") |
    {round:(.[0]|tonumber),arm:.[1],operation:.[2],cpu:((.[4]|tonumber)/(.[3]|tonumber)),
     wall:((.[5]|tonumber)/(.[3]|tonumber)),check:.[6]}] |
group_by(.operation) | map(
    .[0].operation as $key | group_by(.round) | map(pair) |
    if length != $rounds then error("incomplete pairs for " + $key) else . end |
    {operation:$key,baseline:(map(.baseline)|median|pretty),candidate:(map(.candidate)|median|pretty),
     cpuSpeedup:(map(.cpu)|median|pretty),wins:(map(select(.cpu>1))|length),
     wallSpeedup:(map(.wall)|median|pretty)})
